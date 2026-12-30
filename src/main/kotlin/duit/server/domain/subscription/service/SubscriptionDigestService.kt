package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import jakarta.persistence.EntityManager
import org.hibernate.Session
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.sql.Connection
import java.time.Duration
import java.time.LocalDateTime

/**
 * 조용한 시간에 미뤄 둔 푸시([duit.server.domain.alarm.entity.Alarm.pushPending])를 아침에 사용자당 한 건으로 보낸다.
 * 구독 알람뿐 아니라 바뀐 공고 알람과 글 알람도 여기로 모인다.
 *
 * - 보낸 알람은 표시를 지운다. 같은 트랜잭션에서 잠그고 지우므로, 서버 두 대가 함께 돌아도 한쪽만 보낸다.
 * - 그 사이 앱에서 읽은 알람, 푸시를 끈 사용자, 너무 오래된 알람([PENDING_PUSH_LIFETIME])은 보내지 않고 표시만 지운다.
 * - 푸시는 커밋 뒤에 나간다. 트랜잭션이 실패하면 표시가 남아 다음 실행에서 다시 보낸다.
 */
@Service
class SubscriptionDigestService(
    private val alarmRepository: AlarmRepository,
    private val pushSender: SubscriptionPushSender,
    private val entityManager: EntityManager,
) {

    /**
     * 스케줄러가 부르는 바깥 트랜잭션이어야 한다 (첫 SQL 전에 격리 수준을 정한다 — [useReadCommitted]).
     * @return 보낼 푸시 (사용자당 한 건)
     */
    @Transactional
    fun sendPending(now: LocalDateTime): List<SubscriptionPush> {
        useReadCommitted()
        val ids = alarmRepository.lockPushPendingIds()
        if (ids.isEmpty()) return emptyList()

        val alarms = ids.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(alarmRepository::findAllWithPushTargetByIdIn)
            // 다시 올린 알람은 ID 가 예전 것이라 올린 때로 견준다
            .sortedWith(compareByDescending(Alarm::createdAt).thenByDescending { it.id })
        ids.chunked(IN_CLAUSE_CHUNK_SIZE).forEach(alarmRepository::clearPushPending)

        val freshSince = now.minus(PENDING_PUSH_LIFETIME)
        val pushes = alarms
            .filter { !it.isRead && it.createdAt >= freshSince && it.user.allowsPush() }
            .groupBy { it.user.id!! }
            .map { (userId, userAlarms) -> SubscriptionPushComposer.forUser(userId, userAlarms, overnight = true) }
        pushSender.sendAfterCommit(pushes)
        return pushes
    }

    /**
     * 이 트랜잭션을 READ COMMITTED 로 돌린다. 잠금이 찾은 행에만 걸려(갭 잠금 없음), 그동안 공고 수집이 새 알람을 저장하는 것을 막지 않는다.
     * MySQL 기본(REPEATABLE READ)이면 미뤄 둔 알람 앞뒤 틈까지 잠가 알람 insert 가 이 트랜잭션이 끝날 때까지 기다린다.
     *
     * 이 서버는 트랜잭션이 끝나면 커넥션을 반납하는 모드라 `@Transactional(isolation = …)` 을 쓸 수 없다 (application.yml).
     * 그래서 첫 SQL 전에 커넥션에 직접 정하고, 커넥션 풀(Hikari)이 반납받을 때 원래 수준으로 되돌린다.
     */
    private fun useReadCommitted() {
        entityManager.unwrap(Session::class.java).doWork { connection ->
            if (connection.transactionIsolation != Connection.TRANSACTION_READ_COMMITTED) {
                connection.transactionIsolation = Connection.TRANSACTION_READ_COMMITTED
            }
        }
    }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000

        /** 아침에 보내지 못하고 하루가 지난 알람은 "밤사이" 소식이 아니므로 알림함에만 둔다 */
        val PENDING_PUSH_LIFETIME: Duration = Duration.ofHours(24)
    }
}
