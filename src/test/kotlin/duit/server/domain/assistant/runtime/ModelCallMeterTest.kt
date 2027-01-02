package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.entity.TurnUsage
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.TokenEstimator
import duit.server.infrastructure.external.llm.ChatStreamListener
import duit.server.infrastructure.external.llm.LlmErrorKind
import duit.server.infrastructure.external.llm.LlmException
import duit.server.infrastructure.external.llm.LlmUsage
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("모델 호출 하나에 든 비용")
class ModelCallMeterTest {

    private val usageService = AssistantUsageService(
        mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), AssistantProperties(), mockk(), mockk(), mockk(),
    )
    private val estimator = TokenEstimator(jacksonObjectMapper())
    private val given = LlmUsage(promptTokens = 10_000, cachedTokens = 9_000, completionTokens = 500, reasoningTokens = 400, costUsd = null)

    private fun meter(listener: ChatStreamListener = ChatStreamListener.NONE) = ModelCallMeter(10_000, usageService, estimator, listener)

    @Test
    fun `게이트웨이가 알려 준 사용량이 있으면 그대로 쓴다`() {
        val meter = meter().apply { onContentDelta("가".repeat(5_000)) }

        assertThat(meter.completed(given)).isEqualTo(usageService.usageOf(given))
    }

    @Test
    fun `받다가 멈춘 답은 보낸 글과 받은 생각·답·도구 인자로 어림한다`() {
        val meter = meter().apply {
            onReasoningDelta("가".repeat(1_000))
            onContentDelta("나".repeat(1_000))
            onToolArgumentsDelta("다".repeat(1_000))
        }

        // 10,000 × 0.03 + 3,000 × 0.12
        assertThat(meter.failed(LlmException(LlmErrorKind.CANCELLED, "멈춤")))
            .isEqualTo(TurnUsage(modelCalls = 1, promptTokens = 10_000, completionTokens = 3_000, costMicros = 660))
    }

    @Test
    fun `아무것도 받지 못하고 실패한 호출은 세지 않지만, 사용자가 멈춘 호출은 보낸 글만큼 센다`() {
        assertThat(meter().failed(LlmException(LlmErrorKind.UNAVAILABLE, "장애"))).isEqualTo(TurnUsage.ZERO)
        assertThat(meter().failed(LlmException(LlmErrorKind.CANCELLED, "멈춤")).costMicros).isEqualTo(300)
    }

    @Test
    fun `끊겨서 다시 받은 답은 앞에서 받은 것까지 더한다`() {
        val retries = mutableListOf<Int>()
        val meter = meter(object : ChatStreamListener {
            override fun onRetry(attempt: Int) {
                retries += attempt
            }
        })

        meter.onRetry(2)
        meter.onReasoningDelta("가".repeat(1_000))
        meter.onRetry(3)

        val total = meter.completed(given)
        assertThat(total.modelCalls).isEqualTo(2)
        assertThat(total.costMicros).isEqualTo(usageService.usageOf(given).costMicros + 300 + 120)
        assertThat(retries).containsExactly(2, 3)
    }

    @Test
    fun `끝까지 받았는데 사용량이 오지 않으면 어림한다`() {
        val meter = meter().apply { onContentDelta("가".repeat(1_000)) }

        assertThat(meter.completed(null).costMicros).isEqualTo(300 + 120)
    }
}
