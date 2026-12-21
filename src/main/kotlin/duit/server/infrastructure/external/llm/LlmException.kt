package duit.server.infrastructure.external.llm

import java.time.Duration

enum class LlmErrorKind(val retryable: Boolean) {
    /** 요청이 잘못됐다 (우리 버그) */
    BAD_REQUEST(false),

    /** 프롬프트가 모델 컨텍스트보다 길다. 대화를 더 접고 다시 보낸다 */
    CONTEXT_TOO_LONG(false),

    /** 키가 틀렸거나 막혔다 */
    AUTH(false),

    /** 게이트웨이 잔액이 없다 */
    INSUFFICIENT_BALANCE(false),

    /** 키에 건 지출 한도를 넘었다 */
    BUDGET_EXCEEDED(false),
    RATE_LIMITED(true),
    OVERLOADED(true),
    UNAVAILABLE(true),
    TIMEOUT(true),
    NETWORK(true),

    /** 스트림이 끝을 알리지 않고 끊겼다 */
    INCOMPLETE(true),
    CANCELLED(false),

    /** 응답을 읽을 수 없다 */
    MALFORMED(false);

    /** 공급자 쪽 돈 문제: 한동안 부르지 않는다 */
    val blocksProvider: Boolean get() = this == AUTH || this == INSUFFICIENT_BALANCE || this == BUDGET_EXCEEDED
}

class LlmException(
    val kind: LlmErrorKind,
    message: String,
    val status: Int? = null,
    val retryAfter: Duration? = null,
    /** 화면에 글이 나간 뒤 실패했다 (다시 보내면 같은 글이 두 번 나간다) */
    val afterVisibleOutput: Boolean = false,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
