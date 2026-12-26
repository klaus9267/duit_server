package duit.server.domain.friend.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/** [user] 가 [blocked] 를 차단했다. 차단된 사람은 친구 요청도 약속도 보낼 수 없고, 차단됐다는 것은 알리지 않는다 */
@Entity
@Table(
    name = "user_blocks",
    uniqueConstraints = [UniqueConstraint(name = "uk_user_blocks_user_blocked", columnNames = ["user_id", "blocked_id"])],
    indexes = [Index(name = "idx_user_blocks_blocked", columnList = "blocked_id")],
)
class UserBlock(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val blocked: User,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
)
