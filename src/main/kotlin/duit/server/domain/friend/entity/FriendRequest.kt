package duit.server.domain.friend.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDateTime

/**
 * 친구가 되자고 한 것. 한 사람이 같은 사람에게 보낸 요청은 한 행이고, 다시 보내면 그 행을 다시 쓴다. 친구가 되면 지운다.
 *
 * 받는 사람이 거절해도 보낸 사람에게는 기다리는 중으로 보인다. 거절한 사람에게 다시 보낸 요청은 한동안 보이지 않는다
 */
@Entity
@Table(
    name = "friend_requests",
    uniqueConstraints = [UniqueConstraint(name = "uk_friend_requests_pair", columnNames = ["requester_id", "receiver_id"])],
    indexes = [
        Index(name = "idx_friend_requests_receiver", columnList = "receiver_id"),
        Index(name = "idx_friend_requests_requested", columnList = "requested_at"),
    ],
)
class FriendRequest(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val requester: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receiver_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val receiver: User,

    requestedAt: LocalDateTime,
) {
    @Column(nullable = false)
    var requestedAt: LocalDateTime = requestedAt
        protected set

    /** 보낸 사람이 거뒀다 */
    @Column(nullable = false)
    var cancelled: Boolean = false
        protected set

    /** 받는 사람이 받지 않기로 한 때 */
    var declinedAt: LocalDateTime? = null
        protected set

    /** 받는 사람에게 마지막으로 알린 때 */
    var notifiedAt: LocalDateTime? = null
        protected set

    /** 보낸 사람이 답을 기다리고 있다 */
    fun isWaiting(now: LocalDateTime): Boolean = !cancelled && now < requestedAt + OPEN_FOR

    /** 받는 사람이 답할 수 있다 */
    fun isAnswerable(now: LocalDateTime): Boolean = isWaiting(now) && declinedAt == null

    fun requestAgain(now: LocalDateTime) {
        requestedAt = now
        cancelled = false
        declinedAt = declinedAt?.takeIf { now < it + OPEN_FOR }
    }

    fun cancel() {
        cancelled = true
    }

    fun decline(now: LocalDateTime) {
        declinedAt = now
    }

    /** 받는 사람에게 알려야 하면 알린 때를 적고 true 를 준다. 거두고 다시 보내기를 되풀이해도 하루에 한 번만 알린다 */
    fun takeNotice(now: LocalDateTime): Boolean {
        if (declinedAt != null || notifiedAt?.let { now < it + NOTICE_INTERVAL } == true) return false
        notifiedAt = now
        return true
    }

    companion object {
        /** 답이 없는 요청은 이만큼 뒤에 없던 일이 된다. 거절도 이만큼 이어진다 */
        val OPEN_FOR: Duration = Duration.ofDays(30)
        private val NOTICE_INTERVAL: Duration = Duration.ofDays(1)
    }
}
