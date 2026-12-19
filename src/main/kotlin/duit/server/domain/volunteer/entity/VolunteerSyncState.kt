package duit.server.domain.volunteer.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Duration
import java.time.LocalDateTime

@Entity
@Table(name = "volunteer_sync_states")
class VolunteerSyncState(
    @Id
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    val task: VolunteerSyncTask,

    @Column(name = "last_started_at")
    var lastStartedAt: LocalDateTime? = null,

    @Column(name = "last_succeeded_at")
    var lastSucceededAt: LocalDateTime? = null,

    @Column(name = "last_failed_at")
    var lastFailedAt: LocalDateTime? = null,

    @Column(name = "last_error", length = 500)
    var lastError: String? = null,
) {
    /**
     * 마지막으로 시작한 지 [VolunteerSyncTask.interval] 이 지났다.
     * 마지막 실행이 실패했으면 [RETRY_AFTER_FAILURE] 뒤에 다시 한다 (주기가 더 짧으면 주기대로).
     * 일일 한도에 닿은 실패는 클라이언트가 외부를 부르지 않고 끝내므로 다시 해도 한도를 쓰지 않는다.
     */
    fun isDue(now: LocalDateTime): Boolean {
        val startedAt = lastStartedAt ?: return true
        val wait = if (lastRunFailed) minOf(task.interval, RETRY_AFTER_FAILURE) else task.interval
        return Duration.between(startedAt, now) >= wait.minus(SCHEDULER_JITTER)
    }

    /** 마지막 실행이 실패로 끝났다 (그 뒤로 성공한 적이 없다) */
    val lastRunFailed: Boolean
        get() = lastFailedAt?.let { failedAt -> lastSucceededAt?.let { failedAt > it } ?: true } ?: false

    fun start(now: LocalDateTime) {
        lastStartedAt = now
    }

    fun succeed(now: LocalDateTime) {
        lastSucceededAt = now
        lastError = null
    }

    fun fail(now: LocalDateTime, error: String) {
        lastFailedAt = now
        lastError = error.take(500)
    }

    companion object {
        /** 스케줄러 틱이 조금 늦게 돌아도 한 주기를 건너뛰지 않게 둔다 */
        private val SCHEDULER_JITTER: Duration = Duration.ofMinutes(1)
        private val RETRY_AFTER_FAILURE: Duration = Duration.ofMinutes(30)
    }
}
