package duit.server.domain.friend.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Duration
import java.time.LocalDateTime

/** [user] 가 보낸 링크. 누르면 친구가 되거나([FriendLinkKind.ONE] …), 쉬는 날만 보인다. QR 도 같은 링크를 그린 것이다 */
@Entity
@Table(
    name = "friend_links",
    uniqueConstraints = [UniqueConstraint(name = "uk_friend_links_token", columnNames = ["token"])],
    indexes = [
        Index(name = "idx_friend_links_user", columnList = "user_id"),
        Index(name = "idx_friend_links_expires", columnList = "expires_at"),
    ],
)
class FriendLink(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    /** 주소에 들어가는 추측할 수 없는 값 */
    @Column(nullable = false, updatable = false, length = TOKEN_LENGTH)
    val token: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    val kind: FriendLinkKind,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
) {
    @Column(nullable = false, updatable = false)
    val expiresAt: LocalDateTime = createdAt + kind.openFor

    /** 주인이 닫았거나, 한 사람용 링크로 친구가 된 때 */
    var closedAt: LocalDateTime? = null
        protected set

    /** 한 사람에게 보낸 쉬는 날 링크를 처음 연 브라우저 */
    @Column(length = VIEWER_KEY_LENGTH)
    var viewerKey: String? = null
        protected set

    /** 이때까지 누르면 바로 친구가 된다. 지나면 주인이 확인한다 */
    val instantUntil: LocalDateTime
        get() = createdAt + kind.instantFor

    fun isOpen(now: LocalDateTime): Boolean = closedAt == null && now < expiresAt

    fun isInstant(now: LocalDateTime): Boolean = now < instantUntil

    fun close(now: LocalDateTime) {
        closedAt = closedAt ?: now
    }

    /** 처음 연 브라우저를 기억한다. @return 이 브라우저에서 볼 수 있는지 */
    fun openIn(viewer: String): Boolean {
        viewerKey = viewerKey ?: viewer
        return viewerKey == viewer
    }

    companion object {
        const val TOKEN_LENGTH = 32
        const val VIEWER_KEY_LENGTH = 64
    }
}

enum class FriendLinkKind(
    /** 만든 지 이만큼 안에 누르면 바로 친구가 된다 */
    val instantFor: Duration,
    /** 이만큼 지나면 열리지 않는다 */
    val openFor: Duration,
    /** 친구가 되는 링크가 아니라, 듀잇을 쓰지 않는 사람이 웹에서 쉬는 날만 보는 링크다 */
    val daysOffOnly: Boolean = false,
) {
    /** 화면에 띄운 QR. 눈앞에 있는 사람이 찍는다. 듀잇이 없으면 설치하고 이어서 들어오므로 하루는 열어 두고, 그때는 주인이 확인한다 */
    QR(instantFor = Duration.ofMinutes(10), openFor = Duration.ofDays(1)),

    /** 한 사람에게 보내는 링크. 한 사람이 친구가 되면 닫힌다 */
    ONE(instantFor = Duration.ofDays(7), openFor = Duration.ofDays(7)),

    /** 여러 명에게 보내는 링크. 누른 사람을 주인이 한 명씩 확인한다 */
    MANY(instantFor = Duration.ZERO, openFor = Duration.ofDays(7)),

    /** 한 사람에게 보내는 쉬는 날. 처음 연 브라우저에서만 다시 열린다 */
    DAYS_OFF_ONE(instantFor = Duration.ZERO, openFor = Duration.ofDays(7), daysOffOnly = true),

    /** 여러 명에게 보내는 쉬는 날 */
    DAYS_OFF_MANY(instantFor = Duration.ZERO, openFor = Duration.ofDays(7), daysOffOnly = true),
}
