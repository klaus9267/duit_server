package duit.server.domain.wake.entity

import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * [user] 의 알람을 울리는 폰. 한 사람에 하나이고, 마지막으로 알람을 맡긴 폰이다.
 *
 * - 한 사람의 알람을 바꾸는 트랜잭션은 이 행을 먼저 잠근다
 * - 맡긴 뒤로 폰이 로그아웃하면 [LoginDevice.sessionNo] 가 [sessionNo] 와 달라진다. 그런 행은 없는 것으로 본다
 */
@Entity
@Table(
    name = "wake_phones",
    indexes = [Index(name = "idx_wake_phones_login_device", columnList = "login_device_id")],
)
class WakePhone(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    loginDevice: LoginDevice,
    confirmedAt: LocalDateTime,
) {
    @Id
    val userId: Long? = null

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "login_device_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    var loginDevice: LoginDevice = loginDevice
        protected set

    @Column(nullable = false)
    var sessionNo: Int = loginDevice.sessionNo
        protected set

    /** 이 번호까지 받은 근무와 설정으로 알람을 맞췄다 ([duit.server.domain.sync.entity.SyncState.revision]). 모르면 0 */
    @Column(nullable = false)
    var confirmedRevision: Long = 0
        protected set

    @Column(nullable = false)
    var confirmedAt: LocalDateTime = confirmedAt
        protected set

    /** 알람을 울릴 수 있는지 폰이 살핀 결과 ([duit.server.domain.wake.dto.WakePhoneCheck]) */
    @Column(length = CHECK_LENGTH)
    var checkJson: String? = null
        protected set

    /** 바뀐 근무를 폰이 모르는 것을 저녁에 처음 본 때 */
    var unconfirmedSince: LocalDateTime? = null
        protected set

    /** 알람을 확인하지 못했다고 마지막으로 알린 날 */
    var remindedOn: LocalDate? = null
        protected set

    /** 폰이 답하지 않는 동안 잇따라 알린 횟수 */
    @Column(nullable = false)
    var reminderCount: Int = 0
        protected set

    /** 출근 전에 울린 알람에 답이 없었던 때. 소식이 없는 동안에는 처음 것을 둔다 */
    private var silentSince: LocalDateTime? = null

    /** 맡긴 뒤로 로그아웃하지 않았다 */
    val isSignedIn: Boolean
        get() = sessionNo == loginDevice.sessionNo

    /** 답이 없던 때부터 지금까지 앱도 연 적이 없으면 그때. 앱을 지웠을 수 있다. 소식이 있으면 null */
    val quietSince: LocalDateTime?
        get() = silentSince?.takeIf { loginDevice.openedAt <= it }

    /**
     * [loginDevice] 가 [revision] 번까지 받은 근무로 알람을 맞췄다
     * @param sessionNo 요청이 들고 온 번호. 그사이 로그아웃했으면 기기의 것보다 작다
     */
    fun confirm(loginDevice: LoginDevice, sessionNo: Int, revision: Long, checkJson: String?, now: LocalDateTime) {
        this.loginDevice = loginDevice
        this.sessionNo = sessionNo
        this.checkJson = checkJson
        confirmedRevision = revision
        confirmedAt = now
        unconfirmedSince = null
        reminderCount = 0
        silentSince = null
    }

    /** 답이 없던 것을 잊는다. 사람이 알람에 답했거나, 깨워 줄 사람이 새로 생겼다 */
    fun forgetSilence() {
        silentSince = null
    }

    /** 출근 전에 울린 알람에 답이 없다 */
    fun missAnswer(now: LocalDateTime) {
        silentSince = quietSince ?: now
    }

    /**
     * 저녁에 살펴보니 폰이 모르는 변경이 있다. 방금 바뀐 것은 폰이 곧 받아 가므로 [UNCONFIRMED_GRACE] 뒤에도 그대로일 때 알린다.
     * @return 지금 알려야 하는지
     */
    fun remindUnconfirmed(now: LocalDateTime): Boolean {
        val today = now.toLocalDate()
        val since = unconfirmedSince?.takeIf { it.toLocalDate() == today } ?: now.also { unconfirmedSince = it }
        if (now < since + UNCONFIRMED_GRACE || remindedOn == today || reminderCount >= MAX_REMINDERS) return false
        remindedOn = today
        reminderCount++
        return true
    }

    companion object {
        const val CHECK_LENGTH = 2_000

        /** 살피는 간격(10분)보다 조금 짧다 */
        private val UNCONFIRMED_GRACE: Duration = Duration.ofMinutes(9)

        /** 이만큼 알려도 폰이 답하지 않으면 쓰지 않는 폰으로 본다 */
        const val MAX_REMINDERS = 3
    }
}
