package duit.server.domain.device.entity

import duit.server.application.security.DeviceSession
import duit.server.domain.diary.entity.DiaryVault
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 로그인한 기기. 기기 목록에 보여 주고, 다른 기기에서 로그아웃시킬 때 쓴다.
 *
 * - [deviceKey]: 앱이 설치될 때 만든 임의의 값. 같은 사람이 같은 기기로 다시 로그인하면 같은 행을 쓴다
 * - [sessionNo]: 토큰에 함께 넣는 번호. 로그아웃하면 하나 올라가고, 그보다 작은 번호의 토큰은 받지 않는다 ([DeviceSession])
 * - [authTime]: 이 기기가 쓴 소셜 로그인 시각 (epoch 초). 앱은 저장해 둔 소셜 로그인으로 스스로 다시 들어오므로,
 *   로그아웃한 뒤에는 그 전에 한 소셜 로그인을 받지 않는다. 사람이 새로 로그인하면 시각도 새것이다
 *
 * 로그아웃한 기기의 행도 남긴다. 꺼져 있던 기기가 한참 뒤에 켜져 저장된 로그인으로 들어오는 일이 있어서다
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "login_devices",
    uniqueConstraints = [UniqueConstraint(name = "uk_login_devices_user_key", columnNames = ["user_id", "device_key"])],
    indexes = [Index(name = "idx_login_devices_signed_out_at", columnList = "signed_out_at")],
)
class LoginDevice(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, updatable = false, length = KEY_LENGTH)
    val deviceKey: String,

    @Column(nullable = false, length = NAME_LENGTH)
    var name: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var platform: DevicePlatform,

    @Column(length = APP_VERSION_LENGTH)
    var appVersion: String? = null,

    @Column(nullable = false)
    var authTime: Long,

    @Column(nullable = false)
    var openedAt: LocalDateTime,

    @Column(nullable = false)
    var sessionNo: Int = FIRST_SESSION_NO,

    @Column(nullable = false)
    var signedIn: Boolean = true,

    var signedOutAt: LocalDateTime? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    /** 이 기기에서 연 일지 ([DiaryVault.vaultId]). 지금 켜진 것과 같을 때만 열려 있다. 껐다 다시 켜면 ID 가 달라져 모든 기기에서 저절로 잠긴다 */
    @Column(length = DiaryVault.ID_LENGTH)
    var diaryVaultId: String? = null
        protected set

    /** 사람이 마지막으로 소셜 로그인을 한 시각 */
    val signedInAt: LocalDateTime
        get() = LocalDateTime.ofInstant(Instant.ofEpochSecond(authTime), ZoneId.systemDefault())

    val session: DeviceSession
        get() = DeviceSession(deviceId = id!!, sessionNo = sessionNo)

    /** 이 소셜 로그인으로 들어와도 되는지. 로그아웃한 기기라면 그 뒤에 새로 로그인한 것이어야 한다 */
    fun accepts(authTime: Long): Boolean =
        signedIn || authTime > (signedOutAt?.atZone(ZoneId.systemDefault())?.toEpochSecond() ?: 0)

    fun signIn(name: String, platform: DevicePlatform, appVersion: String?, authTime: Long) {
        this.name = name
        this.platform = platform
        this.appVersion = appVersion
        this.authTime = authTime
        signedIn = true
    }

    fun signOut(now: LocalDateTime) {
        if (!signedIn) return
        signedIn = false
        signedOutAt = now
        sessionNo++
        lockDiary()
    }

    fun openDiary(vaultId: String) {
        diaryVaultId = vaultId
    }

    fun lockDiary() {
        diaryVaultId = null
    }

    companion object {
        const val KEY_LENGTH = 64
        const val NAME_LENGTH = 40
        const val APP_VERSION_LENGTH = 20
        const val FIRST_SESSION_NO = 1
    }
}
