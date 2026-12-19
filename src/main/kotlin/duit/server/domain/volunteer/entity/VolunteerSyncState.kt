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
    /** 마지막으로 시작한 지 [VolunteerSyncTask.interval] 이 지났다. 실패해도 다음 주기까지 기다린다 (외부 한도를 아낀다) */
    fun isDue(now: LocalDateTime): Boolean =
        lastStartedAt?.let { Duration.between(it, now) >= task.interval.minus(SCHEDULER_JITTER) } ?: true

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
    }
}
