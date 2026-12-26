package duit.server.domain.friend.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDateTime

/**
 * 여럿이 한꺼번에 친구가 되는 방. 옆 사람이 불러 준 네 자리 번호나 QR 로 들어온다.
 * 번호는 짧아 우연히 맞힐 수도 있으므로, 연 사람이 모인 사람을 보고 눌러야 모두 서로 친구가 된다
 */
@Entity
@Table(
    name = "friend_rooms",
    uniqueConstraints = [UniqueConstraint(name = "uk_friend_rooms_token", columnNames = ["token"])],
    indexes = [
        Index(name = "idx_friend_rooms_host", columnList = "host_id"),
        Index(name = "idx_friend_rooms_expires", columnList = "expires_at"),
    ],
)
class FriendRoom(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "host_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val host: User,

    /** 모두에게 생길 그룹의 이름이기도 하다 */
    @Column(nullable = false, updatable = false, length = FriendGroup.NAME_LENGTH)
    val name: String,

    /** 불러 주는 번호. 열려 있는 방끼리만 겹치지 않는다 */
    @Column(nullable = false, updatable = false, length = CODE_LENGTH)
    val code: String,

    /** QR 에 들어가는 추측할 수 없는 값 */
    @Column(nullable = false, updatable = false, length = FriendLink.TOKEN_LENGTH)
    val token: String,

    /** 이미 있는 모임에 더 부르는 방이면 그 모임. 새 모임이면 null 이고 이 방의 번호가 모임 번호가 된다 */
    @Column(updatable = false)
    private val gatheringId: Long? = null,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
) {
    @Column(nullable = false, updatable = false)
    val expiresAt: LocalDateTime = createdAt + OPEN_FOR

    var closedAt: LocalDateTime? = null
        protected set

    /** 모두 친구가 됐다 */
    @Column(nullable = false)
    var completed: Boolean = false
        protected set

    val gathering: Long
        get() = gatheringId ?: id!!

    fun status(now: LocalDateTime): FriendRoomStatus = when {
        completed -> FriendRoomStatus.COMPLETED
        closedAt != null || now >= expiresAt -> FriendRoomStatus.CLOSED
        else -> FriendRoomStatus.OPEN
    }

    fun close(now: LocalDateTime) {
        closedAt = closedAt ?: now
    }

    fun complete(now: LocalDateTime) {
        completed = true
        close(now)
    }

    companion object {
        const val CODE_LENGTH = 4
        val OPEN_FOR: Duration = Duration.ofMinutes(10)
    }
}

enum class FriendRoomStatus {
    OPEN,

    /** 모두 서로 친구가 됐다 */
    COMPLETED,

    /** 연 사람이 닫았거나 시간이 지났다 */
    CLOSED,
}

/** 방에 있는 사람. 연 사람도 들어 있다. 앱은 사람을 회원 번호가 아니라 이 행의 [id] 로 가리킨다 */
@Entity
@Table(
    name = "friend_room_members",
    uniqueConstraints = [UniqueConstraint(name = "uk_friend_room_members_room_user", columnNames = ["room_id", "user_id"])],
    indexes = [Index(name = "idx_friend_room_members_user", columnList = "user_id")],
)
class FriendRoomMember(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val room: FriendRoom,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,
)
