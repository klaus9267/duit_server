package duit.server.domain.diary.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 잠근 일지. "다른 기기에서도 보기" 를 켠 회원에게 하나 있고, 끄면 장·사진과 함께 지운다.
 *
 * - [vaultId]: 앱이 켤 때 만든 임의의 값. 껐다 다시 켜면 달라지므로, 늦게 도착한 요청이 새로 켠 일지를 건드리지 못한다
 * - [passwordKey], [recoveryKey]: 비밀번호와 복구 코드로 따로 감싼 같은 열쇠. 비밀번호를 바꿔도 장은 그대로다
 * - [revision]: 장이 바뀔 때마다 하나씩 올라가는 번호. 고치는 트랜잭션은 이 행을 먼저 잠가 한 사람의 변경을 한 줄로 세운다
 * - [epoch]: 이 번호들이 어느 때의 것인지. 켠 시각이고, 백업에서 되살렸으면 그때의 시각으로 바꾼다. 그러면 기기들이 처음부터 다시 맞춘다
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(name = "diary_vaults")
class DiaryVault(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, updatable = false, length = ID_LENGTH)
    val vaultId: String,

    @Embedded
    @AttributeOverrides(
        AttributeOverride(name = "salt", column = Column(name = "password_salt", nullable = false, length = WrappedDiaryKey.MAX_SALT_BYTES)),
        AttributeOverride(name = "memoryKib", column = Column(name = "password_memory_kib", nullable = false)),
        AttributeOverride(name = "iterations", column = Column(name = "password_iterations", nullable = false)),
        AttributeOverride(name = "parallelism", column = Column(name = "password_parallelism", nullable = false)),
        AttributeOverride(
            name = "wrappedKey",
            column = Column(name = "password_wrapped_key", nullable = false, length = WrappedDiaryKey.MAX_WRAPPED_KEY_BYTES),
        ),
    )
    var passwordKey: WrappedDiaryKey,

    @Embedded
    @AttributeOverrides(
        AttributeOverride(name = "salt", column = Column(name = "recovery_salt", nullable = false, length = WrappedDiaryKey.MAX_SALT_BYTES)),
        AttributeOverride(name = "memoryKib", column = Column(name = "recovery_memory_kib", nullable = false)),
        AttributeOverride(name = "iterations", column = Column(name = "recovery_iterations", nullable = false)),
        AttributeOverride(name = "parallelism", column = Column(name = "recovery_parallelism", nullable = false)),
        AttributeOverride(
            name = "wrappedKey",
            column = Column(name = "recovery_wrapped_key", nullable = false, length = WrappedDiaryKey.MAX_WRAPPED_KEY_BYTES),
        ),
    )
    var recoveryKey: WrappedDiaryKey,

    @Column(nullable = false, updatable = false)
    val epoch: Long,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    @Id
    val userId: Long? = null

    /** 감싼 열쇠를 몇 번째 바꾼 것인지. 두 기기가 동시에 비밀번호를 바꿀 때 앞의 것을 모르고 덮어쓰지 않게 한다 */
    @Column(nullable = false)
    var keyVersion: Int = FIRST_KEY_VERSION
        protected set

    @Column(nullable = false)
    var revision: Long = 0
        protected set

    var lastSavedAt: LocalDateTime? = null
        protected set

    /** 장 하나를 저장한다. 그 변경의 번호를 준다 */
    fun nextRevision(now: LocalDateTime): Long {
        lastSavedAt = now
        return ++revision
    }

    fun changeKeys(passwordKey: WrappedDiaryKey, recoveryKey: WrappedDiaryKey) {
        this.passwordKey = passwordKey
        this.recoveryKey = recoveryKey
        keyVersion++
    }

    companion object {
        const val ID_LENGTH = 36
        const val ID_FORMAT = "[A-Za-z0-9_-]{16,$ID_LENGTH}"
        const val FIRST_KEY_VERSION = 1
    }
}
