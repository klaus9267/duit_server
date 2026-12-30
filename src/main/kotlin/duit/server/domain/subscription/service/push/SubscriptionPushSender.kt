package duit.server.domain.subscription.service.push

import duit.server.application.config.PushExecutorConfig
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserTokenRow
import duit.server.infrastructure.external.firebase.FCMService
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.Executor

/**
 * 구독 푸시를 트랜잭션 커밋 뒤 푸시 전용 스레드에서 보낸다 (performance D-023).
 *  - 승인 API·수집 작업이 FCM 왕복을 기다리지 않고, 그동안 DB 커넥션을 잡고 있지도 않는다.
 *  - 트랜잭션이 롤백되면 푸시도 나가지 않는다.
 *
 * 받는 사람의 기기 토큰은 호출한 트랜잭션 안에서 한 번에 읽어 둔다 (사용자마다 조회하지 않는다).
 */
@Component
class SubscriptionPushSender(
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val fcmService: FCMService,
    @Qualifier(PushExecutorConfig.PUSH_EXECUTOR) private val pushExecutor: Executor,
) {

    fun sendAfterCommit(pushes: List<SubscriptionPush>) {
        if (pushes.isEmpty()) return
        val tokensByUser = pushes.map(SubscriptionPush::userId).distinct()
            .chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(userDeviceTokenRepository::findAllByUserIdIn)
            .groupBy(UserTokenRow::userId)

        val sends = pushes.flatMap { push -> sendsOf(push, tokensByUser[push.userId].orEmpty()) }
        if (sends.isEmpty()) return

        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            sends.forEach(pushExecutor::execute)
            return
        }
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = sends.forEach(pushExecutor::execute)
        })
    }

    private fun sendsOf(push: SubscriptionPush, tokens: List<UserTokenRow>): List<Runnable> {
        val (completing, others) = tokens.partition { push.completedByApp && it.loginDeviceId != null }
        return listOf(completing to fcmService::sendAlarmsToComplete, others to fcmService::sendAlarms)
            .filter { (rows, _) -> rows.isNotEmpty() }
            .map { (rows, send) ->
                Runnable { send(rows.map(UserTokenRow::token), push.title, push.body, push.data, push.timeSensitiveFor) }
            }
    }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
    }
}
