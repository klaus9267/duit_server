package duit.server.domain.sync.service

import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.infrastructure.external.firebase.SilentPushSender
import duit.server.infrastructure.external.firebase.SilentPushType
import jakarta.annotation.PreDestroy
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * 한 기기에서 바꾼 것을 다른 기기가 바로 받아 가도록, 화면에 뜨지 않고 앱만 깨우는 푸시를 보낸다.
 * 앱을 열지 않아도 그 폰의 알람과 위젯이 바뀐 근무를 따라간다.
 *
 * 달력을 꾸미는 동안에는 변경이 몇 초마다 온다. 앱을 너무 자주 깨우면 폰이 푸시를 버리므로, [QUIET] 동안 조용해지면 한 번,
 * 계속 바뀌는 동안에는 [MAX_WAIT] 마다 한 번 보낸다. 푸시가 오지 않아도 앱은 켜질 때 스스로 받아 간다
 */
@Component
class SyncPushNotifier(
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val silentPushSender: SilentPushSender,
) {
    private class Waiting(val since: Long) {
        var lastChangedAt: Long = since
        val changedBy = HashSet<Long?>()
    }

    private val waiting = HashMap<Long, Waiting>()

    /** [deviceId] 기기에서 바꾼 것이 저장됐다. 서버가 바꿨으면 null */
    fun changed(userId: Long, deviceId: Long?) = changed(userId, deviceId, System.nanoTime())

    @Synchronized
    internal fun changed(userId: Long, deviceId: Long?, now: Long) {
        waiting.getOrPut(userId) { Waiting(now) }.apply {
            lastChangedAt = now
            changedBy += deviceId
        }
    }

    @Scheduled(fixedDelay = CHECK_MILLIS)
    fun sendDue() = sendDue(System.nanoTime())

    internal fun sendDue(now: Long) =
        send(take { now - it.lastChangedAt >= QUIET.toNanos() || now - it.since >= MAX_WAIT.toNanos() })

    /** 서버가 꺼질 때는 기다리던 것을 바로 보낸다 */
    @PreDestroy
    fun sendAll() = send(take { true })

    @Synchronized
    private fun take(isDue: (Waiting) -> Boolean): Map<Long, Set<Long?>> {
        val due = waiting.filterValues(isDue).mapValues { (_, it) -> it.changedBy }
        waiting -= due.keys
        return due
    }

    private fun send(changedByUser: Map<Long, Set<Long?>>) {
        if (changedByUser.isEmpty()) return
        val tokens = userDeviceTokenRepository.findAllOfLoginDevices(changedByUser.keys)
            // 혼자 바꾼 기기는 이미 알고 있다
            .filterNot { changedByUser.getValue(it.userId) == setOf(it.loginDeviceId) }
            .map { it.token }
        silentPushSender.sendAfterCommit(tokens, SilentPushType.SYNC)
    }

    companion object {
        private const val CHECK_MILLIS = 2_000L
        internal val QUIET: Duration = Duration.ofSeconds(10)
        internal val MAX_WAIT: Duration = Duration.ofMinutes(1)
    }
}
