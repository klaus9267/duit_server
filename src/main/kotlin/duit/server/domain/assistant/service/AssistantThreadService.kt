package duit.server.domain.assistant.service

import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.entity.AssistantThread
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.user.repository.UserRepository
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/**
 * 사용자당 하나뿐인 대화와 그 차례 잠금.
 *
 * 잠금은 조건부 UPDATE 라 서버가 여러 대여도 한 사용자는 한 번에 한 차례만 돈다. 도는 차례는 [renew] 로 잡은 시각을 늦추고,
 * 서버가 죽어 [AssistantProperties.Run.staleTurnAfter] 동안 늦추지 못한 잠금은 다음 질문이 가져간다.
 */
@Service
class AssistantThreadService(
    private val threadRepository: AssistantThreadRepository,
    private val userRepository: UserRepository,
    private val transactionTemplate: TransactionTemplate,
    private val properties: AssistantProperties,
    private val clock: AssistantClock,
) {
    /** 대화가 없으면 만든다 */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun ensure(userId: Long): AssistantThread {
        find(userId)?.let { return it }
        try {
            transactionTemplate.executeWithoutResult {
                threadRepository.saveAndFlush(AssistantThread(user = userRepository.getReferenceById(userId)))
            }
        } catch (_: DataIntegrityViolationException) {
            // 같은 사용자의 다른 요청이 먼저 만들었다
        }
        return find(userId) ?: error("대화를 만들지 못했습니다")
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun find(userId: Long): AssistantThread? = transactionTemplate.execute { threadRepository.findByUserId(userId) }

    /** @return 잡은 잠금 토큰. 다른 차례가 돌고 있으면 null */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun acquire(userId: Long): String? {
        val token = UUID.randomUUID().toString()
        val now = clock.now()
        val acquired = transactionTemplate.execute {
            threadRepository.acquireRun(userId, token, now, now.minus(properties.run.staleTurnAfter))
        } == 1
        return token.takeIf { acquired }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun renew(userId: Long, token: String): Boolean =
        transactionTemplate.execute { threadRepository.renewRun(userId, token, clock.now()) } == 1

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun release(userId: Long, token: String) {
        transactionTemplate.executeWithoutResult { threadRepository.releaseRun(userId, token) }
    }
}
