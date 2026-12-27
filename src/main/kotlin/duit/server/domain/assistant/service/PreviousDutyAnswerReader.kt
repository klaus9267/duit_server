package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.repository.AssistantTurnRepository
import org.springframework.data.domain.Limit
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

/**
 * 앞서 근무표를 보고 한 답을 찾는다.
 *
 * 그런 답은 다음 대화에 남기지 않는다. 그래도 "그럼 그다음 주는?", "아까 짜 준 계획에서 하나만 바꿔 줘" 에는 이어서 답해야 하므로,
 * 근무표를 다시 읽을 때만 바로 앞의 답을 함께 준다. 읽기를 껐으면 근무표를 읽지 못하니 이 답도 나가지 않는다
 */
@Component
class PreviousDutyAnswerReader(
    private val turnRepository: AssistantTurnRepository,
    private val widgetInputService: AssistantWidgetInputService,
    private val objectMapper: ObjectMapper,
) {
    fun read(userId: Long, now: LocalDateTime): PreviousDutyAnswer? {
        val turn = turnRepository.findLastFromDuties(userId, since = now.minus(REMEMBERED_FOR), Limit.of(1)).firstOrNull() ?: return null
        val answer = TurnParts.plainText(turn.partsJson, objectMapper).takeIf(String::isNotBlank) ?: return null
        return PreviousDutyAnswer(
            question = turn.userText.take(MAX_QUESTION_CHARS),
            answer = answer.take(MAX_ANSWER_CHARS),
            widgetInputs = widgetInputService.noteOf(userId, turn)?.take(MAX_INPUTS_CHARS),
        )
    }

    companion object {
        private val REMEMBERED_FOR: Duration = Duration.ofDays(1)
        private const val MAX_QUESTION_CHARS = 200
        private const val MAX_ANSWER_CHARS = 1_500
        private const val MAX_INPUTS_CHARS = 600
    }
}

data class PreviousDutyAnswer(
    val question: String,
    val answer: String,
    /** 그 답의 위젯에 사용자가 넣은 값 */
    val widgetInputs: String?,
)
