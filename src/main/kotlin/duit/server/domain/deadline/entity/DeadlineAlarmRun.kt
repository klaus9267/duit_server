package duit.server.domain.deadline.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import org.springframework.data.domain.Persistable
import java.time.LocalDateTime

/**
 * 빠짐없이 보낸 마감 알림 회차. 행이 없는 회차는 아직 보내지 않았거나 보내다 멈춘 것이라 그날 안에 다시 한다.
 * 키(회차 시각)를 직접 정하므로 [Persistable] 로 새 엔티티임을 알린다.
 */
@Entity
@Table(name = "deadline_alarm_runs")
class DeadlineAlarmRun(
    @Id
    @Column(name = "slot_at", nullable = false)
    val slotAt: LocalDateTime,

    @Column(name = "finished_at", nullable = false)
    val finishedAt: LocalDateTime,

    @Column(name = "alarm_count", nullable = false)
    val alarmCount: Int,
) : Persistable<LocalDateTime> {

    @Transient
    private var isNewEntity: Boolean = true

    override fun getId(): LocalDateTime = slotAt

    override fun isNew(): Boolean = isNewEntity

    @PostLoad
    @PostPersist
    fun markPersisted() {
        isNewEntity = false
    }
}
