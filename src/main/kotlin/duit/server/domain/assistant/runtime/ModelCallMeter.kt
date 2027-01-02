package duit.server.domain.assistant.runtime

import duit.server.domain.assistant.entity.TurnUsage
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.TokenEstimator
import duit.server.infrastructure.external.llm.ChatStreamListener
import duit.server.infrastructure.external.llm.LlmErrorKind
import duit.server.infrastructure.external.llm.LlmException
import duit.server.infrastructure.external.llm.LlmUsage

/**
 * 모델 호출 하나에 든 비용을 잰다.
 *
 * 게이트웨이는 끝까지 받은 답에만 사용량을 알려 준다. 받다가 멈추거나 끊긴 답, 끊겨서 다시 받은 답에도 비용은 들었으므로
 * 보낸 글과 받은 글의 길이로 어림한다. 빼놓으면 멈추기를 되풀이하는 것만으로 하루 비용 한도를 피할 수 있다.
 * 캐시로 얼마나 읽었는지는 알 수 없어 할인 없이 센다.
 *
 * @param promptTokens 보낸 글의 길이 (어림)
 */
class ModelCallMeter(
    private val promptTokens: Int,
    private val usageService: AssistantUsageService,
    private val tokenEstimator: TokenEstimator,
    private val listener: ChatStreamListener = ChatStreamListener.NONE,
) : ChatStreamListener {
    private val received = StringBuilder()

    /** 끊겨서 버린 시도에 든 비용 */
    private var discarded = TurnUsage.ZERO

    /** 끝까지 받았다 */
    fun completed(usage: LlmUsage?): TurnUsage = discarded + (usage?.let(usageService::usageOf) ?: estimate())

    /** 받지 못했다. 사용자가 멈춘 호출은 받은 것이 없어도 모델이 읽기 시작한 것으로 본다 */
    fun failed(e: LlmException): TurnUsage =
        if (e.kind == LlmErrorKind.CANCELLED || received.isNotEmpty()) discarded + estimate() else discarded

    override fun onReasoningDelta(text: String) {
        received.append(text)
        listener.onReasoningDelta(text)
    }

    override fun onContentDelta(text: String) {
        received.append(text)
        listener.onContentDelta(text)
    }

    override fun onToolCallStarted(name: String) = listener.onToolCallStarted(name)

    override fun onToolArgumentsDelta(text: String) {
        received.append(text)
        listener.onToolArgumentsDelta(text)
    }

    override fun onRetry(attempt: Int) {
        if (received.isNotEmpty()) discarded += estimate()
        received.setLength(0)
        listener.onRetry(attempt)
    }

    private fun estimate(): TurnUsage = usageService.usageOf(
        LlmUsage(
            promptTokens = promptTokens.toLong(),
            cachedTokens = 0,
            completionTokens = tokenEstimator.estimate(received.toString()).toLong(),
            reasoningTokens = 0,
            costUsd = null,
        )
    )
}
