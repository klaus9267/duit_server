package duit.server.domain.friend.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.io.Serializable
import java.time.LocalDate

/** 친구를 묶어 보는 그룹. 이름은 만든 사람만 본다. 한 친구를 여러 그룹에 넣을 수 있다 */
@Entity
@Table(
    name = "friend_groups",
    uniqueConstraints = [UniqueConstraint(name = "uk_friend_groups_gathering_user", columnNames = ["gathering_id", "user_id"])],
    indexes = [Index(name = "idx_friend_groups_user", columnList = "user_id")],
)
class FriendGroup(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, length = NAME_LENGTH)
    var name: String,

    /**
     * 방에서 함께 친구가 된 모임. 그때 모두에게 생긴 그룹들이 같은 번호를 갖는다. 혼자 만든 그룹이면 null.
     * 번호는 처음 만난 방([FriendRoom])의 id 이다
     */
    @Column(updatable = false)
    val gatheringId: Long? = null,
) {
    /** 이 모임 사람들에게 보여 주는 내 시작일 (입사일). 아직 모르면 null */
    var startOn: LocalDate? = null

    companion object {
        /** 앱은 12자까지 받는다. 이모지 하나가 여러 자로 세지는 것까지 받아 준다 */
        const val NAME_LENGTH = 50
    }
}

/** 그룹에 넣은 친구. 친구를 끊으면 함께 지워진다 */
@Entity
@Table(
    name = "friend_group_members",
    indexes = [Index(name = "idx_friend_group_members_friendship", columnList = "friendship_id")],
)
class FriendGroupMember(
    @EmbeddedId
    val id: FriendGroupMemberId,

    @MapsId("groupId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val group: FriendGroup,

    @MapsId("friendshipId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "friendship_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val friendship: Friendship,
)

@Embeddable
data class FriendGroupMemberId(
    val groupId: Long,
    val friendshipId: Long,
) : Serializable
