package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.dto.AssistantSuggestion
import duit.server.domain.assistant.tool.ConfirmAction

/**
 * 화면에 그릴 차례 조각 (assistant_turns.parts_json, 스트림 이벤트). 클라이언트 계약은 rules/assistant.md.
 *
 * - text: 답 글 (마크다운 일부)
 * - widget: 검증한 위젯 (fallbackText 는 위젯을 못 그리는 클라이언트·요약용)
 * - confirm: 사용자 확인이 필요한 서버 일 (버튼마다 actionId)
 * - notice: 안내 (한도, 중단 등)
 * - suggestions: 이어서 물을 만한 말
 */
sealed interface TurnPart {
    fun toJson(mapper: ObjectMapper): ObjectNode

    /** 요약·검색에 쓰는 글 */
    val plainText: String
}

data class TextPart(val text: String) : TurnPart {
    override val plainText get() = text
    override fun toJson(mapper: ObjectMapper): ObjectNode = mapper.createObjectNode().put("type", "text").put("text", text)
}

data class WidgetPart(val widget: ObjectNode, val fallbackText: String) : TurnPart {
    override val plainText get() = "[위젯] $fallbackText"
    override fun toJson(mapper: ObjectMapper): ObjectNode = mapper.createObjectNode().apply {
        put("type", "widget")
        set<JsonNode>("widget", widget)
        put("fallbackText", fallbackText)
    }
}

data class ConfirmPart(
    val text: String,
    val actions: List<ConfirmAction>,
    /** 앱이 스스로 그리는 '취소' 자리에 올 버튼. 거절한 것을 서버도 알아야 할 때만 있다 */
    val cancel: ConfirmAction? = null,
) : TurnPart {
    override val plainText get() = "[확인 요청] $text"
    override fun toJson(mapper: ObjectMapper): ObjectNode = mapper.createObjectNode().apply {
        put("type", "confirm")
        put("text", text)
        putArray("actions").apply {
            actions.forEach { addObject().put("label", it.label).put("actionId", it.actionId).put("style", it.style) }
        }
        cancel?.let { putObject("cancel").put("label", it.label).put("actionId", it.actionId) }
    }
}

data class NoticePart(val level: String, val code: String, val text: String) : TurnPart {
    override val plainText get() = "[안내] $text"
    override fun toJson(mapper: ObjectMapper): ObjectNode =
        mapper.createObjectNode().put("type", "notice").put("level", level).put("code", code).put("text", text)
}

data class SuggestionsPart(val items: List<AssistantSuggestion>) : TurnPart {
    override val plainText get() = ""
    override fun toJson(mapper: ObjectMapper): ObjectNode = mapper.createObjectNode().apply {
        put("type", "suggestions")
        putArray("items").apply { items.forEach { addObject().put("label", it.label).put("text", it.text) } }
    }
}

object TurnParts {
    fun toJson(parts: List<TurnPart>, mapper: ObjectMapper): ArrayNode = mapper.createArrayNode().apply { parts.forEach { add(it.toJson(mapper)) } }

    /** 저장된 조각을 다시 읽는다 (끝난 차례에 다시 붙을 때) */
    fun fromJson(partsJson: String?, mapper: ObjectMapper): List<TurnPart> {
        val parts = partsJson?.takeIf(String::isNotBlank)?.let { runCatching { mapper.readTree(it) }.getOrNull() } ?: return emptyList()
        return parts.mapNotNull { part ->
            when (part.path("type").asText()) {
                "text" -> TextPart(part.path("text").asText())
                "widget" -> (part.get("widget") as? ObjectNode)?.let { WidgetPart(it, part.path("fallbackText").asText()) }
                "confirm" -> ConfirmPart(
                    part.path("text").asText(),
                    part.path("actions").map { ConfirmAction(it.path("label").asText(), it.path("actionId").asText(), it.path("style").asText("danger")) },
                    part.get("cancel")?.let { ConfirmAction(it.path("label").asText(), it.path("actionId").asText()) },
                )
                "notice" -> NoticePart(part.path("level").asText("info"), part.path("code").asText(), part.path("text").asText())
                "suggestions" -> SuggestionsPart(part.path("items").map { AssistantSuggestion(it.path("label").asText(), it.path("text").asText()) })
                else -> null
            }
        }
    }

    /** 저장된 조각에서 글만 뽑는다 (지난 대화 검색, 압축 실패 시 요약) */
    fun plainText(partsJson: String?, mapper: ObjectMapper): String {
        val parts = partsJson?.takeIf(String::isNotBlank)?.let { runCatching { mapper.readTree(it) }.getOrNull() } ?: return ""
        return parts.mapNotNull { part ->
            when (part.path("type").asText()) {
                "text" -> part.path("text").asText()
                "widget" -> "[위젯] " + part.path("fallbackText").asText()
                "confirm" -> "[확인 요청] " + part.path("text").asText()
                else -> null
            }
        }.joinToString("\n").trim()
    }
}
