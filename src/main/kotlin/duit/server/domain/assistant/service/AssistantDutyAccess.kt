package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.entity.AssistantTurn
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.TurnHub
import duit.server.domain.common.extensions.runAfterCommit
import duit.server.infrastructure.external.llm.ChatMessage
import duit.server.infrastructure.external.llm.ChatRole
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 비서가 이 사용자의 근무표를 읽어도 되는지.
 *
 * 근무를 처음 물을 때 비서가 먼저 묻고([QUESTION]), 사용자는 '기억과 설정' 에서 언제든 바꾼다.
 * 도구가 불릴 때마다 여기서 확인하므로 끄면 바로 읽지 못한다.
 */
@Service
class AssistantDutyAccess(
    private val threadRepository: AssistantThreadRepository,
    private val turnRepository: AssistantTurnRepository,
    private val turnHub: TurnHub,
    private val liveHub: AssistantLiveHub,
    private val objectMapper: ObjectMapper,
    private val clock: AssistantClock,
) {
    @Transactional(readOnly = true)
    fun isAllowed(userId: Long): Boolean = threadRepository.findDutyAccess(userId) ?: false

    @Transactional
    fun change(userId: Long, allowed: Boolean) {
        threadRepository.updateDutyAccess(userId, allowed, clock.now())
    }

    /** 묻는 카드가 아직 대답을 기다리고 있을 때만 켠다. 답이 끝난 카드를 다시 눌러 설정이 바뀌지 않게 한다 */
    @Transactional
    fun allowAgain(userId: Long, turnId: Long?) {
        if (waitingTurn(userId, turnId) != null) change(userId, allowed = true)
    }

    /** 읽지 말라고 했다. 물어보느라 멈춰 둔 답을 [DECLINED] 로 끝낸다. 거절한 것은 남기지 않아 다음에 근무를 물으면 다시 묻는다 */
    @Transactional
    fun decline(userId: Long, turnId: Long?) {
        change(userId, allowed = false)
        val turn = waitingTurn(userId, turnId) ?: return
        val messages = ChatMessage.listFromJson(turn.messagesJson, objectMapper).dropLast(1) + ChatMessage(ChatRole.ASSISTANT, content = DECLINED)
        val parts = TurnParts.fromJson(turn.partsJson, objectMapper).map { if (it is ConfirmPart && it.cancel != null) TextPart(DECLINED) else it }
        turn.settle(
            messagesJson = objectMapper.writeValueAsString(ChatMessage.listToJson(messages, objectMapper)),
            partsJson = objectMapper.writeValueAsString(TurnParts.toJson(parts, objectMapper)),
        )
        runAfterCommit {
            turnHub.forget(userId, turn.id!!)
            liveHub.publishHistoryChanged(userId)
        }
    }

    private fun waitingTurn(userId: Long, turnId: Long?): AssistantTurn? =
        turnId?.let { turnRepository.findOwned(userId, it) }?.takeIf { it.isWaiting }

    companion object {
        /** 첫 줄이 제목이다 */
        const val QUESTION = "근무표를 읽어도 될까요?\n내 근무 종류와 시간만 읽어요. 친구 근무와 일지, 급여는 보내지 않아요."
        const val ALLOWED = "이제 근무표를 읽을 수 있어요. 한 번 더 물어봐 주세요."
        const val DECLINED = "알겠어요. 근무표는 읽지 않을게요. 마음이 바뀌면 오른쪽 위 기억과 설정에서 켜요."
    }
}
