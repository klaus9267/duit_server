package duit.server.domain.assistant.service

import duit.server.infrastructure.external.llm.ChatMessage
import duit.server.infrastructure.external.llm.ToolDefinition
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ceil

/**
 * 토큰 수 어림. 공급자 토크나이저를 서버에 두지 않으므로 글자 종류별로 넉넉하게 세고,
 * 실제 응답의 prompt_tokens 로 보정 계수를 맞춰 간다 ([calibrate]). 컨텍스트 상한 판단에 쓴다.
 * 비용은 게이트웨이가 사용량을 알려 주지 않은 호출에만 이것으로 어림한다.
 */
@Component
class TokenEstimator(private val objectMapper: ObjectMapper) {
    private val correction = AtomicReference(1.0)

    fun estimate(text: String?): Int {
        if (text.isNullOrEmpty()) return 0
        var asciiWord = 0
        var asciiOther = 0
        var whitespace = 0
        var wide = 0
        var supplementary = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                Character.isHighSurrogate(ch) -> {
                    supplementary++
                    i++
                }
                ch.isWhitespace() -> whitespace++
                ch.code < 128 && ch.isLetterOrDigit() -> asciiWord++
                ch.code < 128 -> asciiOther++
                else -> wide++
            }
            i++
        }
        val raw = asciiWord / ASCII_WORD_CHARS_PER_TOKEN + asciiOther / ASCII_SYMBOL_CHARS_PER_TOKEN +
            whitespace / WHITESPACE_PER_TOKEN + wide * WIDE_TOKENS_PER_CHAR + supplementary * SUPPLEMENTARY_TOKENS
        return ceil(raw * correction.get()).toInt()
    }

    fun estimateMessage(message: ChatMessage): Int =
        MESSAGE_OVERHEAD + estimate(message.content) + estimate(message.reasoningContent) +
            message.toolCalls.sumOf { TOOL_CALL_OVERHEAD + estimate(it.name) + estimate(it.arguments) }

    fun estimateMessages(messages: List<ChatMessage>): Int = messages.sumOf(::estimateMessage)

    fun estimateTools(tools: List<ToolDefinition>): Int = tools.sumOf { TOOL_CALL_OVERHEAD + estimate(objectMapper.writeValueAsString(it.toJson(objectMapper))) }

    /** 실제 프롬프트 토큰으로 보정 계수를 조금씩 맞춘다. 작은 요청은 오차가 커서 쓰지 않는다 */
    fun calibrate(estimated: Int, actual: Long) {
        if (estimated < MIN_CALIBRATION_TOKENS || actual <= 0) return
        val current = correction.get()
        val observed = (actual.toDouble() / (estimated / current)).coerceIn(MIN_CORRECTION, MAX_CORRECTION)
        correction.set((current * (1 - ALPHA) + observed * ALPHA).coerceIn(MIN_CORRECTION, MAX_CORRECTION))
    }

    fun correctionFactor(): Double = correction.get()

    companion object {
        private const val ASCII_WORD_CHARS_PER_TOKEN = 3.6
        private const val ASCII_SYMBOL_CHARS_PER_TOKEN = 1.6
        private const val WHITESPACE_PER_TOKEN = 6.0
        private const val WIDE_TOKENS_PER_CHAR = 1.0
        private const val SUPPLEMENTARY_TOKENS = 2.0
        private const val MESSAGE_OVERHEAD = 6
        private const val TOOL_CALL_OVERHEAD = 12
        private const val MIN_CALIBRATION_TOKENS = 2_000
        private const val ALPHA = 0.2
        private const val MIN_CORRECTION = 0.75
        private const val MAX_CORRECTION = 1.5
    }
}
