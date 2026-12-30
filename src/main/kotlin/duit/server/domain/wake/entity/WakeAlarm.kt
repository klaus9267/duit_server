package duit.server.domain.wake.entity

import duit.server.domain.duty.entity.DutyKind
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDate
import java.time.LocalDateTime

/** 폰이 맡긴 알람 하나. 근무한 날과 종류마다 하나이고, 예비 알람이나 미룬 알람은 없다. 울린 다음 날 지운다 */
@Entity
@Table(
    name = "wake_alarms",
    uniqueConstraints = [UniqueConstraint(name = "uk_wake_alarms_user_date_kind", columnNames = ["user_id", "duty_date", "kind"])],
    indexes = [Index(name = "idx_wake_alarms_rings_at", columnList = "rings_at")],
)
class WakeAlarm(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val phone: WakePhone,

    /** 어느 근무 때문에 울리는지. 근무를 시작하는 날이라 나이트 뒤의 알람은 이 다음 날 울린다 */
    @Column(nullable = false, updatable = false)
    val dutyDate: LocalDate,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    val kind: WakeAlarmKind,

    ringsAt: LocalDateTime,
) {
    @Column(nullable = false)
    var ringsAt: LocalDateTime = ringsAt
        protected set

    /** 일어났다고 답한 때 */
    var awakeAt: LocalDateTime? = null
        protected set

    /** 답이 없어 살핀 때. 한 번만 살핀다 */
    var checkedAt: LocalDateTime? = null
        protected set

    /** 답이 없다고 알려 준 사람의 회원 번호. 그 사람이 탈퇴해도 알람은 남으므로 외래키를 두지 않는다 */
    var alertedHelperId: Long? = null
        protected set

    /** 태블릿을 대신 울렸다 */
    @Column(nullable = false)
    var rangTablet: Boolean = false
        protected set

    /** 같이 일어나는 사람이 마지막으로 깨운 때 */
    var nudgedAt: LocalDateTime? = null
        protected set

    val key: WakeAlarmKey
        get() = WakeAlarmKey(dutyDate, kind)

    /** 앞으로 울릴 시각으로 옮기면 새 알람이다. 앞의 시각에 답한 것은 잊는다. 이미 지난 시각이면 그때 울린 것이므로 시각만 고친다 */
    fun moveTo(ringsAt: LocalDateTime, now: LocalDateTime) {
        if (ringsAt == this.ringsAt) return
        this.ringsAt = ringsAt
        if (ringsAt <= now) return
        awakeAt = null
        checkedAt = null
        alertedHelperId = null
        rangTablet = false
        nudgedAt = null
    }

    /** @return 이번에 처음 답했는지 */
    fun answer(awakeAt: LocalDateTime): Boolean {
        if (this.awakeAt != null) return false
        this.awakeAt = awakeAt
        return true
    }

    /** 답이 없는 것을 살폈다 */
    fun check(alertedHelperId: Long?, rangTablet: Boolean, now: LocalDateTime) {
        checkedAt = now
        this.alertedHelperId = alertedHelperId
        this.rangTablet = rangTablet
    }
}

/** 한 사람의 알람 가운데 하나를 가리킨다 */
data class WakeAlarmKey(val dutyDate: LocalDate, val kind: WakeAlarmKind)

enum class WakeAlarmKind {
    /** 출근하려고 일어난다 */
    WAKE,

    /** 나이트 전에 자 둔 낮잠에서 깬다 */
    NAP,

    /** 나이트를 마치고 자다 일어난다 */
    AFTER_NIGHT;

    /** 못 일어나면 근무에 늦는다. 이때만 사람에게 부탁한다 */
    val isBeforeWork: Boolean get() = this != AFTER_NIGHT

    /** [duty] 때문에 울리는 알람인지. 나이트에는 낮잠에서 깨는 알람과 마치고 자다 깨는 알람만 있다 */
    fun isFor(duty: DutyKind): Boolean = if (this == WAKE) duty.isShift && duty != DutyKind.NIGHT else duty == DutyKind.NIGHT
}
