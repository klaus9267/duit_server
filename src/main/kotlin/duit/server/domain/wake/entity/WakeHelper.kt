package duit.server.domain.wake.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDateTime

/**
 * [user] 가 [helper] 에게 알람에 답이 없으면 깨워 달라고 부탁한 것. 상대가 받아 줘야 켜진다.
 *
 * - 부탁은 한 사람에게만 해 둔다 ([chosen]). 다른 사람에게 부탁해도 앞의 행은 한동안 남아, 돌아오면 받아 준 것이 그대로다
 * - 거절해도 부탁한 사람에게는 기다리는 중으로 보인다. 깨워 주기로 했다가 그만두면 부탁한 사람에게 알리고 행을 지운다
 * - 친구도 같은 병동 사람도 아니게 되면 없는 것으로 본다. 깨워 주기로 한 것이었으면 부탁한 사람에게 저녁에 알리고 지운다
 */
@Entity
@Table(
    name = "wake_helpers",
    uniqueConstraints = [UniqueConstraint(name = "uk_wake_helpers_pair", columnNames = ["user_id", "helper_id"])],
    indexes = [Index(name = "idx_wake_helpers_helper", columnList = "helper_id")],
)
class WakeHelper(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    /** 탈퇴했으면 null */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "helper_id", updatable = false)
    @OnDelete(action = OnDeleteAction.SET_NULL)
    val helper: User?,

    requestedAt: LocalDateTime,
) {
    @Column(nullable = false)
    var requestedAt: LocalDateTime = requestedAt
        protected set

    /** 부탁을 거둔 때 */
    var releasedAt: LocalDateTime? = null
        protected set

    var acceptedAt: LocalDateTime? = null
        protected set

    /** 거절한 때 */
    var declinedAt: LocalDateTime? = null
        protected set

    /** 부탁을 받았다고 마지막으로 알린 때 */
    var notifiedAt: LocalDateTime? = null
        protected set

    /** 지금 이 사람에게 부탁해 두었다 */
    val chosen: Boolean
        get() = releasedAt == null

    /** 부탁을 받은 사람에게 보인다 */
    val isOpen: Boolean
        get() = chosen && declinedAt == null

    /** 답이 없으면 이 사람에게 알린다 */
    val isActive: Boolean
        get() = isOpen && acceptedAt != null

    /** 이 사람에게 부탁한다. 거절한 사람에게는 [DECLINED_FOR] 이 지난 뒤에 부탁한 것부터 다시 보인다 */
    fun choose(now: LocalDateTime) {
        val wasOpen = isOpen
        releasedAt = null
        declinedAt = declinedAt?.takeIf { now < it + DECLINED_FOR }
        if (isOpen && !wasOpen) requestedAt = now
    }

    fun release(now: LocalDateTime) {
        releasedAt = now
    }

    /** 거절한 것을 되돌릴 때도 부른다. 이미 받아 준 부탁이면 false */
    fun accept(now: LocalDateTime): Boolean {
        if (acceptedAt != null) return false
        acceptedAt = now
        declinedAt = null
        return true
    }

    /** 받아 준 적이 없는 부탁으로 되돌린다 */
    fun forgetAcceptance() {
        acceptedAt = null
    }

    /** 부탁을 거절한다. 상대가 이미 거둔 부탁이면 거절할 것이 없다 */
    fun decline(now: LocalDateTime) {
        if (chosen) declinedAt = now
    }

    /** 부탁을 받았다고 알려야 하면 알린 때를 적고 true 를 준다. 골랐다 풀기를 되풀이해도 하루에 한 번만 알린다 */
    fun takeNotice(now: LocalDateTime): Boolean {
        if (acceptedAt != null || declinedAt != null || notifiedAt?.let { now < it + NOTICE_INTERVAL } == true) return false
        notifiedAt = now
        return true
    }

    companion object {
        /** 거절한 사람에게 다시 부탁할 수 있을 때까지 */
        val DECLINED_FOR: Duration = Duration.ofDays(30)
        private val NOTICE_INTERVAL: Duration = Duration.ofDays(1)
    }
}
