package duit.server.domain.assistant.guard

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.TextNode

/**
 * 모델에게 줄 글 정리. 모델의 특수 토큰을 흉내 낸 글(역할 바꿔치기)과 보이지 않는 문자를 지운다.
 * 사용자가 쓴 글뿐 아니라 공고·행사 본문처럼 남이 쓴 글이 실린 도구 결과에도 쓴다.
 * 내용 판단(거절 여부)은 모델과 출력 검사에 맡기고 여기서는 모양만 다듬는다.
 */
object AssistantInputSanitizer {
    /** NEL 과 유니코드 줄·문단 구분자도 모델에게는 줄바꿈이다 */
    private val NEWLINE = Regex("\\r\\n|[\\r\\u0085\\u2028\\u2029]")

    /**
     * 화면에는 안 보이고 모델만 읽는 글자: 너비 없는 문자, 글 방향 문자, 태그 문자(U+E0000~), 변형 선택자.
     * 사람 몰래 지시를 숨기는 데 쓴다. 그림 문자를 잇는 ZWJ(👩‍⚕️, 첫 묶음)와 그림 모양 선택자(U+FE0F)는 남긴다.
     */
    private val INVISIBLE = Regex("([\\p{So}\\p{Sk}\\uFE0F]\\u200D(?=\\p{So}))|[\\p{Cf}\\u034F\\uFE00-\\uFE0E\\x{E0100}-\\x{E01EF}]")
    private val CONTROL = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F-\\u009F]")

    /**
     * `<｜User｜>`, `<|im_start|>`, `<think>`, `<｜DSML｜invoke name="…">` 같은 대화 형식 토큰.
     * 공백을 되짚지 않는다 (`*+`). 되짚으면 `<` 뒤에 공백만 길게 이어 쓴 글 하나에 몇 초씩 걸린다
     */
    private val SPECIAL_TOKENS = Regex(
        "<\\s*+(?:/\\s*+)?｜(?:[^<>\\n]{0,200}>)?|" +
            "<\\s*+(?:/\\s*+)?\\|(?:[^<>|\\n]{0,40}\\|\\s*>|\\s*dsml\\s*\\|[^<>\\n]{0,200}>)|" +
            "</?\\s*(?:think|thinking|reasoning|system|tool_calls?|tool_response|tool_results?|function_calls?|function_results?|invoke|parameter)" +
            "(?:\\s[^<>\\n]{0,200}+)?\\s*+/?>",
        RegexOption.IGNORE_CASE,
    )
    private val MANY_NEWLINES = Regex("\\n{4,}")

    fun sanitize(raw: String): String = neutralize(raw).replace(MANY_NEWLINES, "\n\n\n").trim()

    /** 화면 문맥(클라이언트가 보낸 화면 이름 등)은 한 줄로 짧게 */
    fun sanitizeLine(raw: String?, maxLength: Int): String? = raw?.let(::oneLine)?.take(maxLength)?.takeIf(String::isNotEmpty)

    fun oneLine(raw: String): String = sanitize(raw).replace(WHITESPACE, " ")

    /** 도구 결과의 모든 글과 이름을 다듬는다. 줄과 빈칸은 그대로 둔다 */
    fun neutralize(node: JsonNode): JsonNode = when (node) {
        is TextNode -> TextNode.valueOf(neutralize(node.textValue()))
        is ObjectNode -> JsonNodeFactory.instance.objectNode().also { copy ->
            node.fields().forEach { (name, value) -> copy.set<JsonNode>(neutralize(name), neutralize(value)) }
        }
        is ArrayNode -> JsonNodeFactory.instance.arrayNode(node.size()).also { copy -> node.forEach { copy.add(neutralize(it)) } }
        else -> node
    }

    fun neutralize(raw: String): String = raw
        .replace(NEWLINE, "\n")
        .replace(INVISIBLE) { it.groupValues[1] }
        .replace(CONTROL, "")
        .replace(SPECIAL_TOKENS, " ")

    private val WHITESPACE = Regex("\\s+")
}
