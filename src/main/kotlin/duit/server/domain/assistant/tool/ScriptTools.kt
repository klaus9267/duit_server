package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.guard.AssistantInputSanitizer
import duit.server.domain.assistant.script.ScriptFailureKind
import duit.server.domain.assistant.script.ScriptHost
import duit.server.domain.assistant.script.ScriptHostException
import duit.server.domain.assistant.script.ScriptLimits
import duit.server.domain.assistant.script.ScriptOutcome
import duit.server.domain.assistant.script.ScriptSandbox
import duit.server.domain.assistant.ui.EntityRef
import org.springframework.beans.factory.ObjectProvider
import org.springframework.stereotype.Component
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 모델이 짠 JavaScript 를 샌드박스에서 돌린다. 스크립트는 `duit.<camelCase>(인자)` 로 읽기 도구만 부를 수 있고,
 * 그 호출은 이 차례의 사용자 범위([ToolContext.scope])로 돈다 — 스크립트가 사용자를 고를 방법은 없다.
 *
 * 도구 목록이 이 도구를 품고 있어(순환) 목록은 실행할 때 [ObjectProvider] 로 꺼낸다.
 */
@Component
class RunScriptTool(
    private val sandbox: ScriptSandbox,
    private val registryProvider: ObjectProvider<AssistantToolRegistry>,
    private val objectMapper: ObjectMapper,
    private val properties: AssistantProperties,
) : AssistantTool {
    override val name = NAME
    override val description =
        "JavaScript 함수 본문을 실행해 여러 번의 조회를 모으고 세고 정렬·비교한다. duit.searchJobs({...}) 처럼 읽기 도구를 부를 수 있다. " +
            "return 한 값이 결과로 돌아온다. 한 번의 도구 호출로 충분하면 쓰지 않는다."
    override val parameters: ObjectNode = JsonSchema.obj(
        "code" to JsonSchema.string("함수 본문 (마지막에 return)", MAX_CODE),
        "purpose" to JsonSchema.string("사용자 화면에 보일 짧은 설명 (예: 지역별 공고 수를 세고 있어요)", PURPOSE_MAX),
        required = listOf("code"),
    )
    override val readOnly = false

    override fun status(args: ToolArgs): String =
        args.string("purpose", PURPOSE_MAX)?.let { AssistantInputSanitizer.sanitizeLine(it, PURPOSE_MAX) }?.takeIf(String::isNotBlank)
            ?: "필요한 계산을 하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        if (!properties.script.enabled) throw ToolFailure("지금은 스크립트를 쓸 수 없습니다. 도구를 직접 부르세요")
        if (context.viaScript) throw ToolFailure("스크립트 안에서 스크립트를 실행할 수 없습니다")
        val code = args.requiredString("code", MAX_CODE)
        val registry = registryProvider.getObject()
        val functions = registry.readOnlyNames.associateBy(::camelCase)
        val refs: MutableSet<EntityRef> = Collections.synchronizedSet(LinkedHashSet())
        val fromDuties = AtomicBoolean()
        val scriptContext = ToolContext(context.scope, context.turnId, context.now, ToolTurnOutput.NONE, viaScript = true)

        // 스크립트 스레드에서 불린다. registry.execute 가 그 스레드에서 사용자 범위를 다시 세운다
        val host = ScriptHost { function, argsJson ->
            if (function == NOW) return@ScriptHost now(context)
            val toolName = functions[function] ?: throw ScriptHostException("duit.$function 은(는) 없는 함수예요")
            val execution = registry.execute(toolName, argsJson, scriptContext)
            if (execution.isError) {
                throw ScriptHostException(runCatching { objectMapper.readTree(execution.content).path("error").asText() }.getOrNull() ?: "실패했어요")
            }
            refs.addAll(execution.refs)
            if (execution.fromDuties) fromDuties.set(true)
            execution.content
        }
        val limits = ScriptLimits(
            timeout = properties.script.timeout,
            memoryBytes = properties.script.memoryMb * 1024L * 1024L,
            maxHostCalls = properties.script.maxHostCalls,
        )
        val outcome = sandbox.run(code, functions.keys.sorted() + NOW, host, limits)
        val data = objectMapper.createObjectNode()
        when (outcome) {
            is ScriptOutcome.Success -> {
                data.put("ok", true)
                data.set<ObjectNode>("result", runCatching { objectMapper.readTree(outcome.resultJson) }.getOrNull() ?: objectMapper.nullNode())
            }
            is ScriptOutcome.Failure -> {
                data.put("ok", false)
                data.put("error", outcome.message)
                data.put("kind", outcome.kind.name)
                if (outcome.kind == ScriptFailureKind.UNAVAILABLE) data.put("hint", "잠시 뒤 다시 하거나 도구를 직접 부르세요")
            }
        }
        if (outcome.logs.isNotEmpty()) data.put("logs", outcome.logs)
        data.put("toolCalls", outcome.hostCalls)
        return ToolOutput(data, refs.toSet(), fromDuties.get())
    }

    private fun now(context: ToolContext): String = objectMapper.writeValueAsString(
        objectMapper.createObjectNode()
            .put("date", context.now.toLocalDate().toString())
            .put("time", context.now.format(TIME))
            .put("weekday", context.now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN))
            .put("iso", context.now.withNano(0).toString() + "+09:00"),
    )

    companion object {
        const val NAME = "run_script"
        private const val NOW = "now"
        private const val PURPOSE_MAX = 40
        private const val MAX_CODE = 12_000
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")

        /** search_jobs → searchJobs */
        fun camelCase(snake: String): String =
            snake.split('_').filter(String::isNotEmpty).mapIndexed { index, part -> if (index == 0) part else part.replaceFirstChar(Char::uppercaseChar) }.joinToString("")
    }
}
