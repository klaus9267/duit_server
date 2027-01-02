package duit.server.infrastructure.external.llm

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.math.BigDecimal

/**
 * OpenAI 호환 채팅 메시지. 저장(assistant_turns.messages_json)과 전송이 같은 모양이라 JSON 변환을 손으로 적는다
 * (필드 이름이 바뀌면 저장된 대화를 다시 보낼 수 없게 되므로 Jackson 기본 규칙에 맡기지 않는다).
 */
data class ChatMessage(
    val role: ChatRole,
    val content: String? = null,
    /** 생각 (DeepSeek 생각 모드). 도구를 쓰는 대화에서는 다음 요청에 다시 넣어야 한다 */
    val reasoningContent: String? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    /** role = tool 일 때 답하는 도구 호출 ID */
    val toolCallId: String? = null,
) {
    fun toJson(mapper: ObjectMapper): ObjectNode = mapper.createObjectNode().apply {
        put("role", role.wire)
        when {
            content != null -> put("content", content)
            role == ChatRole.ASSISTANT && toolCalls.isNotEmpty() -> putNull("content")
            else -> put("content", "")
        }
        reasoningContent?.takeIf { role == ChatRole.ASSISTANT && it.isNotEmpty() }?.let { put("reasoning_content", it) }
        if (toolCalls.isNotEmpty()) {
            val array = putArray("tool_calls")
            toolCalls.forEach { call ->
                array.addObject().apply {
                    put("id", call.id)
                    put("type", "function")
                    putObject("function").apply {
                        put("name", call.name)
                        put("arguments", call.arguments)
                    }
                }
            }
        }
        toolCallId?.let { put("tool_call_id", it) }
    }

    companion object {
        fun system(content: String) = ChatMessage(ChatRole.SYSTEM, content)
        fun user(content: String) = ChatMessage(ChatRole.USER, content)
        fun tool(toolCallId: String, content: String) = ChatMessage(ChatRole.TOOL, content, toolCallId = toolCallId)

        fun fromJson(node: JsonNode): ChatMessage = ChatMessage(
            role = ChatRole.fromWire(node.path("role").asText()),
            content = node.get("content")?.takeUnless { it.isNull }?.asText(),
            reasoningContent = node.get("reasoning_content")?.takeUnless { it.isNull }?.asText(),
            toolCalls = node.get("tool_calls")?.takeIf { it.isArray }?.map { call ->
                ToolCall(
                    id = call.path("id").asText(),
                    name = call.path("function").path("name").asText(),
                    arguments = call.path("function").path("arguments").asText("{}"),
                )
            } ?: emptyList(),
            toolCallId = node.get("tool_call_id")?.takeUnless { it.isNull }?.asText(),
        )

        fun listToJson(messages: List<ChatMessage>, mapper: ObjectMapper): ArrayNode =
            mapper.createArrayNode().apply { messages.forEach { add(it.toJson(mapper)) } }

        fun listFromJson(raw: String?, mapper: ObjectMapper): List<ChatMessage> =
            raw?.takeIf(String::isNotBlank)?.let { mapper.readTree(it) }?.takeIf { it.isArray }?.map(::fromJson) ?: emptyList()
    }
}

enum class ChatRole(val wire: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
    TOOL("tool");

    companion object {
        fun fromWire(value: String): ChatRole = entries.firstOrNull { it.wire == value }
            ?: throw IllegalArgumentException("알 수 없는 메시지 역할: $value")
    }
}

data class ToolCall(
    val id: String,
    val name: String,
    /** 모델이 만든 인자 JSON (문자열 그대로. 깨져 있을 수 있다) */
    val arguments: String,
)

/** 모델에게 알려줄 도구 하나 (JSON Schema 인자) */
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: ObjectNode,
) {
    fun toJson(mapper: ObjectMapper): ObjectNode = mapper.createObjectNode().apply {
        put("type", "function")
        putObject("function").apply {
            put("name", name)
            put("description", description)
            set<JsonNode>("parameters", parameters)
        }
    }
}

enum class ToolChoice(val wire: String) {
    AUTO("auto"),

    /** 도구 목록은 그대로 두고(프롬프트 캐시 유지) 답만 쓰게 한다 */
    NONE("none"),
}

/** 호출 목적. 로그·비용 집계에 쓴다 */
enum class LlmPurpose {
    TURN,
    COMPACTION,
}

data class ChatRequest(
    val messages: List<ChatMessage>,
    val tools: List<ToolDefinition> = emptyList(),
    val toolChoice: ToolChoice = ToolChoice.AUTO,
    val reasoningEffort: String? = null,
    val maxCompletionTokens: Int,
    /** 답을 JSON 객체로만 받는다 */
    val jsonMode: Boolean = false,
    val purpose: LlmPurpose = LlmPurpose.TURN,
    /** 게이트웨이에 보낼 가명 사용자 ID (실제 ID 가 아니다) */
    val endUserTag: String? = null,
)

enum class FinishReason {
    STOP,
    TOOL_CALLS,

    /** 최대 출력 토큰에 닿아 잘렸다 */
    LENGTH,
    CONTENT_FILTER,
    OTHER;

    companion object {
        fun fromWire(value: String?): FinishReason? = when (value) {
            null, "" -> null
            "stop", "end_turn" -> STOP
            "tool_calls", "function_call", "tool_use" -> TOOL_CALLS
            "length", "max_tokens" -> LENGTH
            "content_filter" -> CONTENT_FILTER
            else -> OTHER
        }
    }
}

data class LlmUsage(
    val promptTokens: Long,
    val cachedTokens: Long,
    val completionTokens: Long,
    val reasoningTokens: Long,
    /** 게이트웨이가 알려준 비용 (USD). 없으면 단가로 계산한다 */
    val costUsd: BigDecimal?,
)

data class ChatCompletion(
    val message: ChatMessage,
    val finishReason: FinishReason,
    /** 스트림이 사용량을 주지 않고 끝났으면 null */
    val usage: LlmUsage?,
    val model: String?,
    val generationId: String?,
    val attempts: Int,
)

/** 스트림 중간 결과. 생각은 화면에 그대로 내보내지 않는다 (상태 표시에만 쓴다) */
interface ChatStreamListener {
    fun onReasoningDelta(text: String) {}
    fun onContentDelta(text: String) {}
    fun onToolCallStarted(name: String) {}
    fun onToolArgumentsDelta(text: String) {}

    /** 출력 전에 실패해 다시 보낸다. 받은 생각·도구 시작 알림은 버린다 */
    fun onRetry(attempt: Int) {}

    companion object {
        val NONE = object : ChatStreamListener {}
    }
}

/** 사용자가 멈춘 차례의 호출을 끊는다 */
fun interface LlmCancellation {
    fun isCancelled(): Boolean

    companion object {
        val NONE = LlmCancellation { false }
    }
}
