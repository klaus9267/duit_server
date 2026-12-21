package duit.server.domain.assistant.guard

/**
 * 사용자 입력 정리. 모델의 특수 토큰을 흉내 낸 글(역할 바꿔치기)과 보이지 않는 문자를 지운다.
 * 내용 판단(거절 여부)은 모델과 출력 검사에 맡기고 여기서는 모양만 다듬는다.
 */
object AssistantInputSanitizer {
    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF\\u00AD]")
    private val CONTROL = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")

    /** `<｜User｜>`, `<|im_start|>`, `<think>` 같은 대화 형식 토큰 */
    private val SPECIAL_TOKENS = Regex("<\\s*[|｜][^<>]{0,40}[|｜]\\s*>|</?\\s*(think|thinking|reasoning|system|tool_call|tool_response)\\s*>", RegexOption.IGNORE_CASE)
    private val MANY_NEWLINES = Regex("\\n{4,}")

    fun sanitize(raw: String): String = raw
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(INVISIBLE, "")
        .replace(CONTROL, "")
        .replace(SPECIAL_TOKENS, " ")
        .replace(MANY_NEWLINES, "\n\n\n")
        .trim()

    /** 화면 문맥(클라이언트가 보낸 화면 이름 등)은 한 줄로 짧게 */
    fun sanitizeLine(raw: String?, maxLength: Int): String? =
        raw?.let(::sanitize)?.replace('\n', ' ')?.replace(Regex("\\s+"), " ")?.trim()?.take(maxLength)?.takeIf(String::isNotEmpty)
}
