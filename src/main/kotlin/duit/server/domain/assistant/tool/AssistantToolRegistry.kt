package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.guard.AssistantInputSanitizer
import duit.server.domain.assistant.service.TokenEstimator
import duit.server.domain.assistant.ui.EntityRef
import duit.server.infrastructure.external.llm.ToolDefinition
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.stereotype.Component

/**
 * 도구 목록과 실행. 모든 도구는 [ToolContext.scope] 의 사용자로 돈다.
 *
 * - 도구 순서는 고정이다 (프롬프트 앞부분이 매번 같아야 공급자 캐시가 맞는다).
 * - 실패는 예외로 차례를 끝내지 않고 `{"error": ...}` 로 모델에게 돌려줘 고쳐 부르게 한다.
 * - 결과가 길면 배열 끝부터 줄여 [AssistantProperties.Context.maxToolResultTokens] 안에 넣는다.
 * - 공고 본문처럼 남이 쓴 글이 모델을 속이지 못하게, 결과 속의 보이지 않는 글자와 대화 형식 토큰을 지운다.
 */
@Component
class AssistantToolRegistry(
    tools: List<AssistantTool>,
    private val objectMapper: ObjectMapper,
    private val tokenEstimator: TokenEstimator,
    private val properties: AssistantProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private val tools: List<AssistantTool> = tools
        .sortedWith(compareBy<AssistantTool> { ORDER.indexOf(it.name).let { index -> if (index < 0) Int.MAX_VALUE else index } }.thenBy { it.name })
        .also { list ->
            val duplicated = list.groupBy { it.name }.filterValues { it.size > 1 }.keys
            check(duplicated.isEmpty()) { "같은 이름의 도구: $duplicated" }
        }
    private val byName = this.tools.associateBy { it.name }

    val definitions: List<ToolDefinition> = this.tools.map { ToolDefinition(it.name, it.description, it.parameters) }

    val readOnlyNames: Set<String> = this.tools.filter { it.readOnly }.map { it.name }.toSet()

    fun find(name: String): AssistantTool? = byName[name]

    fun status(name: String, rawArguments: String?): String =
        byName[name]?.let { tool -> runCatching { tool.status(ToolArgs.of(rawArguments)) }.getOrNull() } ?: "작업하고 있어요"

    fun execute(name: String, rawArguments: String?, context: ToolContext): ToolExecution {
        val started = System.nanoTime()
        val tool = byName[name]
            ?: return failure(name, "알 수 없는 도구입니다: $name", started)
        if (context.viaScript && !tool.readOnly) return failure(name, "스크립트에서는 읽기 도구만 쓸 수 있습니다: $name", started)
        return try {
            val args = ToolArgs.of(rawArguments)
            val output = context.scope.run { tool.execute(args, context) }
            // 스크립트는 결과를 JSON 으로 읽어야 하니 자르지 않는다 (스크립트의 최종 결과가 다시 다듬어지고 잘린다)
            val content = if (context.viaScript) objectMapper.writeValueAsString(output.data) else fit(AssistantInputSanitizer.neutralize(output.data))
            ToolExecution(name, content, isError = false, refs = output.refs, fromDuties = output.fromDuties, elapsedMillis = elapsed(started))
        } catch (e: ToolFailure) {
            failure(name, e.message ?: "실패", started)
        } catch (e: IllegalArgumentException) {
            failure(name, e.message ?: "인자가 올바르지 않습니다", started)
        } catch (e: EntityNotFoundException) {
            failure(name, "찾을 수 없습니다. ID 를 다시 확인하세요", started)
        } catch (e: AccessDeniedException) {
            failure(name, "이 항목은 볼 수 없습니다", started)
        } catch (e: AuthenticationException) {
            failure(name, "이 작업은 할 수 없습니다", started)
        } catch (e: IllegalStateException) {
            failure(name, e.message ?: "지금은 할 수 없습니다", started)
        } catch (e: Exception) {
            log.error("비서 도구 실패: tool={}, turn={}", name, context.turnId, e)
            failure(name, "도구를 실행하다 오류가 났습니다. 다른 방법을 쓰거나 사용자에게 잠시 후 다시 해 달라고 하세요", started)
        }
    }

    private fun failure(name: String, message: String, started: Long) = ToolExecution(
        name = name,
        content = objectMapper.writeValueAsString(objectMapper.createObjectNode().put("error", AssistantInputSanitizer.neutralize(message))),
        isError = true,
        refs = emptySet(),
        elapsedMillis = elapsed(started),
    )

    /** 결과를 토큰 상한 안에 넣는다: 가장 큰 배열의 끝 항목부터 빼고, 그래도 크면 자른다 */
    fun fit(data: JsonNode): String {
        val limit = properties.context.maxToolResultTokens
        var text = objectMapper.writeValueAsString(data)
        if (tokenEstimator.estimate(text) <= limit) return text
        val copy = data.deepCopy<JsonNode>()
        var removed = 0
        while (removed < MAX_SHRINK_STEPS) {
            val array = largestArray(copy) ?: break
            if (array.size() <= 1) break
            array.remove(array.size() - 1)
            removed++
            if (copy is ObjectNode) copy.put("truncated", "결과가 길어 뒤쪽 ${removed}개를 뺐습니다. 범위를 좁혀 다시 찾을 수 있습니다")
            text = objectMapper.writeValueAsString(copy)
            if (tokenEstimator.estimate(text) <= limit) return text
        }
        val keep = (text.length * limit.toDouble() / tokenEstimator.estimate(text)).toInt().coerceAtLeast(MIN_KEEP_CHARS)
        return text.take(keep) + "…(결과가 길어 잘렸습니다)"
    }

    private fun largestArray(node: JsonNode): ArrayNode? {
        var best: ArrayNode? = null
        var bestSize = 0
        fun visit(current: JsonNode) {
            if (current is ArrayNode && current.size() > 1) {
                val size = current.toString().length
                if (size > bestSize) {
                    best = current
                    bestSize = size
                }
            }
            current.forEach(::visit)
        }
        visit(node)
        return best
    }

    private fun elapsed(started: Long) = (System.nanoTime() - started) / 1_000_000

    companion object {
        private const val MAX_SHRINK_STEPS = 200
        private const val MIN_KEEP_CHARS = 500

        /** 도구 순서 (프롬프트 캐시를 위해 고정) */
        val ORDER = listOf(
            "search_jobs", "get_job", "search_companies", "get_company",
            "search_events", "get_event", "list_event_types",
            "search_volunteers", "get_volunteer",
            "get_my_bookmarks", "update_bookmarks", "get_my_subscriptions", "subscribe", "unsubscribe", "get_my_calendar",
            "get_my_duties",
            "remember", "forget", "search_conversation",
            "render_widget", "run_script",
            "decline_answer",
        )
    }
}

data class ToolExecution(
    val name: String,
    /** 모델에게 줄 결과 (JSON 문자열) */
    val content: String,
    val isError: Boolean,
    val refs: Set<EntityRef>,
    val elapsedMillis: Long,
    /** [ToolOutput.fromDuties] */
    val fromDuties: Boolean = false,
)
