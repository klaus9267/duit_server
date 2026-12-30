package duit.server.domain.friend.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/**
 * 지금 친구 추가 화면을 켜 둔 사람. 폰은 블루투스로 [code] 만 알리고, 그 번호가 누구인지는 서버만 안다.
 * 화면을 닫으면 지우고, 위치는 받지도 남기지도 않는다
 */
@Entity
@Table(
    name = "nearby_people",
    uniqueConstraints = [UniqueConstraint(name = "uk_nearby_people_user", columnNames = ["user_id"])],
    indexes = [Index(name = "idx_nearby_people_seen", columnList = "seen_at")],
)
class NearbyPerson(
    /** 화면을 켜 둔 동안 바뀌지 않는다. [code] 가 바뀌어도 앱이 같은 사람으로 이어 그리는 데 쓴다 */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    /** 지금 알리는 번호. 몇 분마다 바뀐다 */
    @Column(nullable = false, length = CODE_LENGTH)
    var code: String,

    /** 바로 앞의 번호. 상대가 바뀌기 직전에 본 것일 수 있어 한 번 더 받아 준다 */
    @Column(length = CODE_LENGTH)
    var previousCode: String? = null,

    @Column(nullable = false)
    var codeIssuedAt: LocalDateTime,

    /** 마지막으로 화면이 켜져 있다고 알린 때 */
    @Column(nullable = false)
    var seenAt: LocalDateTime,
) {
    companion object {
        const val CODE_LENGTH = 8

        /** 헷갈리는 글자(0, 1, 8, 9)가 없는 Base32 */
        const val CODE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    }
}

/** 근처의 [target] 을 눌렀다. 상대도 누르면 친구가 된다 */
@Entity
@Table(
    name = "nearby_presses",
    uniqueConstraints = [UniqueConstraint(name = "uk_nearby_presses_user_target", columnNames = ["user_id", "target_id"])],
    indexes = [
        Index(name = "idx_nearby_presses_target", columnList = "target_id"),
        Index(name = "idx_nearby_presses_pressed", columnList = "pressed_at"),
    ],
)
class NearbyPress(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "target_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val target: User,

    @Column(nullable = false)
    var pressedAt: LocalDateTime,
)
