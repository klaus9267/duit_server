package duit.server.domain.assistant.service

import duit.server.application.common.ErrorCode
import duit.server.domain.assistant.repository.AssistantActionRepository
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.TurnHub
import org.springframework.data.domain.Limit
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/** 나눈 대화를 모두 지운다. 비서가 기억하는 것과 오늘 물은 횟수, 근무표 읽기 설정은 그대로다 */
@Service
class AssistantConversationEraser(
    private val threadService: AssistantThreadService,
    private val threadRepository: AssistantThreadRepository,
    private val turnRepository: AssistantTurnRepository,
    private val actionRepository: AssistantActionRepository,
    private val turnHub: TurnHub,
    private val liveHub: AssistantLiveHub,
    private val transactionTemplate: TransactionTemplate,
    private val clock: AssistantClock,
) {

    /** @throws AssistantException 답을 쓰는 중이다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun clear(userId: Long) {
        val lastTurnId = transactionTemplate.execute { turnRepository.findLatestSizes(userId, PageRequest.of(0, 1)).firstOrNull()?.id } ?: return
        val token = threadService.acquire(userId) ?: throw AssistantException(ErrorCode.ASSISTANT_BUSY, "답을 다 쓴 뒤에 지울 수 있어요")
        try {
            // 요약부터 지운다. 차례를 지우다 멈춰도 다음 질문에 지난 대화가 실리지 않는다.
            // 그 사이 카드의 버튼을 눌러도 서로 기다리지 않게 버튼, 대화 순서로 잠근다 (AssistantActionService.execute)
            transactionTemplate.executeWithoutResult {
                actionRepository.deleteOwned(userId)
                threadRepository.forget(userId, lastTurnId, clock.now())
            }
            do {
                val deleted = transactionTemplate.execute {
                    val ids = turnRepository.findIdsThrough(userId, lastTurnId, Limit.of(BATCH_SIZE))
                    if (ids.isEmpty()) 0 else turnRepository.deleteOwnedIn(userId, ids)
                }
            } while (deleted == BATCH_SIZE)
        } finally {
            threadService.release(userId, token)
        }
        turnHub.forget(userId)
        liveHub.publishHistoryChanged(userId)
    }

    companion object {
        private const val BATCH_SIZE = 500
    }
}
