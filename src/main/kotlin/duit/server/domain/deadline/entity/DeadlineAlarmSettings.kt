package duit.server.domain.deadline.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.MapsId
import jakarta.persistence.OneToOne
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.domain.Persistable
import java.time.LocalDateTime

/**
 * 사용자가 고른 마감 알림 설정. 저장한 적 없는 사용자는 행이 없고 기본값([DeadlineAlarmPreference.DEFAULT])을 쓴다.
 * 알림을 아예 받을지는 회원의 푸시·북마크 알림([duit.server.domain.user.entity.AlarmSettings])이 정하고, 여기에는 언제 받을지만 둔다.
 *
 * 화면이 스위치를 누를 때마다 저장하므로 요청이 겹친다. 저장은 한 문장 upsert 로 한다
 * ([duit.server.domain.deadline.repository.DeadlineAlarmSettingsRepository.upsert]).
 * 키가 회원 ID 라 [Persistable] 로 새 엔티티임을 알린다 ([duit.server.domain.eventtype.entity.EventType] 과 같은 이유).
 */
@Entity
@Table(name = "deadline_alarm_settings")
class DeadlineAlarmSettings(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(name = "week_before", nullable = false)
    val weekBefore: Boolean,

    @Column(name = "three_days_before", nullable = false)
    val threeDaysBefore: Boolean,

    @Column(name = "day_before", nullable = false)
    val dayBefore: Boolean,

    @Column(name = "same_day", nullable = false)
    val sameDay: Boolean,

    @Column(name = "alarm_hour", nullable = false, columnDefinition = "TINYINT")
    val alarmHour: Int,

    @Column(name = "application_start", nullable = false)
    val applicationStart: Boolean,

    @Column(name = "posting_changed", nullable = false)
    val postingChanged: Boolean,

    @Column(name = "updated_at", nullable = false)
    val updatedAt: LocalDateTime = LocalDateTime.now(),
) : Persistable<Long> {

    @Id
    @Column(name = "user_id")
    val userId: Long? = null

    @Transient
    private var isNewEntity: Boolean = true

    fun toPreference() = DeadlineAlarmPreference(
        daysBefore = DeadlineAlarmPreference.daysBefore(weekBefore, threeDaysBefore, dayBefore, sameDay),
        hour = alarmHour,
        applicationStart = applicationStart,
        postingChanged = postingChanged,
    )

    override fun getId(): Long? = userId

    override fun isNew(): Boolean = isNewEntity

    @PostLoad
    @PostPersist
    fun markPersisted() {
        isNewEntity = false
    }
}
