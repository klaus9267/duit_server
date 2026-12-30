package duit.server.domain.ward.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDateTime

/**
 * 병동에 들어가고 싶다고 한 것. 병동을 맡은 사람이 확인하면 들어가고, 이 행은 지워진다.
 *
 * 거두거나 거절해도 행은 남는다. 다시 요청하기를 되풀이해 병동을 맡은 사람에게 알림이 쏟아지지 않게 하는 데 쓴다
 */
@Entity
@Table(
    name = "ward_join_requests",
    uniqueConstraints = [UniqueConstraint(name = "uk_ward_join_requests_user_ward", columnNames = ["user_id", "ward_id"])],
    indexes = [
        Index(name = "idx_ward_join_requests_ward", columnList = "ward_id"),
        Index(name = "idx_ward_join_requests_requested", columnList = "requested_at"),
    ],
)
class WardJoinRequest(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val ward: Ward,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    name: String,

    visibility: WardVisibility,

    invited: Boolean,

    requestedAt: LocalDateTime,
) {
    /** 들어가면 병동에서 보일 이름 */
    @Column(nullable = false, length = WardPerson.NAME_LENGTH)
    var name: String = name
        protected set

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var visibility: WardVisibility = visibility
        protected set

    /** 초대를 받고 한 요청. false 면 병동 이름으로 찾아와 한 요청이라, 병동 사람의 이름을 알려 주지 않는다 */
    @Column(nullable = false)
    var invited: Boolean = invited
        protected set

    @Column(nullable = false)
    var requestedAt: LocalDateTime = requestedAt
        protected set

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: WardJoinRequestStatus = WardJoinRequestStatus.WAITING
        protected set

    /** 병동을 맡은 사람이 거절했거나 내보낸 적이 있다. 확인 없이 들어오는 병동이어도 이 사람은 확인을 거친다 */
    @Column(nullable = false)
    var guarded: Boolean = false
        protected set

    /** 병동을 맡은 사람에게 마지막으로 알린 때 */
    var notifiedAt: LocalDateTime? = null
        protected set

    fun isWaiting(now: LocalDateTime): Boolean = status == WardJoinRequestStatus.WAITING && requestedAt > now - OPEN_FOR

    fun requestAgain(name: String, visibility: WardVisibility, invited: Boolean, now: LocalDateTime) {
        this.name = name
        this.visibility = visibility
        this.invited = invited
        requestedAt = now
        status = WardJoinRequestStatus.WAITING
    }

    fun decline() {
        status = WardJoinRequestStatus.DECLINED
        guarded = true
    }

    /** 내보낸 사람으로 적어 둔다. 요청으로 보이지는 않는다 */
    fun expel(now: LocalDateTime) {
        status = WardJoinRequestStatus.CANCELLED
        guarded = true
        requestedAt = now
    }

    /** 병동을 맡은 사람에게 알려야 하면 알린 때를 적고 true 를 준다. 거두고 다시 요청하기를 되풀이해도 하루에 한 번만 알린다 */
    fun takeNotice(now: LocalDateTime): Boolean {
        if (notifiedAt?.let { now < it + NOTICE_INTERVAL } == true) return false
        notifiedAt = now
        return true
    }

    companion object {
        /** 답이 없으면 이만큼 뒤에 없던 일이 된다 */
        val OPEN_FOR: Duration = Duration.ofDays(30)
        private val NOTICE_INTERVAL: Duration = Duration.ofDays(1)
    }
}

enum class WardJoinRequestStatus {
    /** 병동을 맡은 사람의 답을 기다린다 */
    WAITING,

    /** 병동을 맡은 사람이 받지 않았다. 이름을 고쳐 다시 요청할 수 있게 요청한 사람에게 보인다 */
    DECLINED,

    /** 거두었다 */
    CANCELLED,
}
