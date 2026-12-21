package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.service.AssistantEntityHydrator
import duit.server.domain.assistant.ui.WidgetActionMinter
import duit.server.domain.assistant.ui.WidgetIssue
import duit.server.domain.assistant.ui.WidgetValidationResult
import duit.server.domain.assistant.ui.WidgetValidator
import org.springframework.stereotype.Component

/**
 * 위젯을 화면에 띄운다. 모델이 만든 위젯 JSON 은 서버가 검증·정규화하고, 항목 카드는 DB 의 최신 값으로 채운다.
 * 서버 동작 버튼(북마크·구독)은 이 사용자의 일회성 동작 ID 로 바뀐다 — 모델은 동작을 제안만 한다.
 * 검증에 실패하면 경로와 함께 오류를 돌려줘 모델이 고쳐 다시 부르게 한다.
 */
@Component
class RenderWidgetTool(
    private val validator: WidgetValidator,
    private val hydrator: AssistantEntityHydrator,
    private val objectMapper: ObjectMapper,
) : AssistantTool {
    override val name = "render_widget"
    override val description = "화면에 인터랙티브 위젯(카드·표·차트·계산기·퀴즈·버튼)을 띄운다. 형식은 시스템 지시의 '위젯' 절을 따른다. " +
        "항목 카드는 ref(job:12 처럼)만 주면 서버가 최신 정보로 채운다. 실패하면 errors 를 보고 고쳐 다시 부른다"
    override val parameters: ObjectNode = JsonSchema.obj(
        "widget" to JsonSchema.anyObject("위젯 {title?, state?, computed?, root}"),
        required = listOf("widget"),
    )
    override val readOnly = false

    override fun status(args: ToolArgs) = "화면을 그리고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val spec = specOf(args.node)
        val minter = WidgetActionMinter { context.output.mintAction(it) }
        return when (val result = validator.validate(spec, hydrator, minter)) {
            is WidgetValidationResult.Valid -> {
                context.output.emitWidget(result.widget, result.fallbackText)
                val data = objectMapper.createObjectNode().apply {
                    put("ok", true)
                    put("widgetId", result.widget.path("id").asText())
                    put("note", "화면에 띄웠습니다. 글에서 위젯 내용을 되풀이하지 말고 요점과 다음 할 일만 쓰세요")
                    issues("warnings", result.warnings)
                }
                ToolOutput(data, result.entityRefs)
            }
            is WidgetValidationResult.Invalid -> ToolOutput(
                objectMapper.createObjectNode().apply {
                    put("ok", false)
                    put("note", "위젯을 띄우지 못했습니다. errors 를 고쳐 다시 부르세요")
                    issues("errors", result.errors)
                    issues("warnings", result.warnings)
                }
            )
        }
    }

    /** {"widget": {...}} 가 기본. 문자열 JSON 이나 위젯을 인자 맨 위에 펼친 모양도 받는다 */
    private fun specOf(node: ObjectNode): JsonNode {
        val widget = node.get("widget")
        return when {
            widget == null || widget.isNull -> if (node.has("root")) node else throw ToolFailure("widget 이 필요합니다")
            widget.isObject -> widget
            widget.isTextual -> runCatching { objectMapper.readTree(widget.asText()) }.getOrNull()?.takeIf { it.isObject }
                ?: throw ToolFailure("widget 은 JSON 객체여야 합니다")
            else -> throw ToolFailure("widget 은 JSON 객체여야 합니다")
        }
    }

    private fun ObjectNode.issues(field: String, issues: List<WidgetIssue>) {
        if (issues.isEmpty()) return
        val array = putArray(field)
        issues.forEach { array.addObject().put("path", it.path).put("message", it.message) }
    }
}
