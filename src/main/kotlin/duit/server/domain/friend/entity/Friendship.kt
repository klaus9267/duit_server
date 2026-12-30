package duit.server.domain.friend.entity

import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/**
 * [user] 의 친구 목록에 있는 한 사람. 친구 한 쌍은 언제나 두 행이고, 함께 만들고 함께 지운다.
 * 내가 정한 것(보여 주는 것, 즐겨찾기)은 내 쪽 행에 있으므로, 친구가 나에게 무엇을 보여 주는지는 상대 쪽 행을 본다.
 *
 * 앱은 친구를 회원 번호가 아니라 이 행의 [id] 로 가리킨다. 끊었다가 다시 친구가 되면 번호가 바뀐다
 */
@Entity
@Table(
    name = "friendships",
    uniqueConstraints = [UniqueConstraint(name = "uk_friendships_user_friend", columnNames = ["user_id", "friend_id"])],
    indexes = [Index(name = "idx_friendships_friend", columnList = "friend_id")],
)
class Friendship(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "friend_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val friend: User,

    /** [user] 가 [friend] 에게 보여 주는 것 */
    @Embedded
    var shares: DutySharing = DutySharing(),

    @Column(nullable = false)
    var favorite: Boolean = false,

    /** 친구가 된 때 */
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
)
