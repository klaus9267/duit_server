package duit.server.domain.meetup.entity

import duit.server.domain.friend.entity.Friendship
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDate

/** [user] 가 친구들에게 그날 볼지 물어본 것, 또는 만나기로 적어 둔 약속. 하루에 하나이고 날짜가 지나면 지운다 */
@Entity
@Table(
    name = "meetups",
    uniqueConstraints = [UniqueConstraint(name = "uk_meetups_user_date", columnNames = ["user_id", "meet_on"])],
    indexes = [Index(name = "idx_meetups_date", columnList = "meet_on")],
)
class Meetup(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(nullable = false, updatable = false)
    val meetOn: LocalDate,

    @Embedded
    var plan: MeetupPlan,
)

@Embeddable
data class MeetupPlan(
    /** 만나기로 적어 둔 약속. false 면 볼지 물어본 것이다 */
    @Column(nullable = false)
    val settled: Boolean,

    /** 이 시각부터 빈다 (0시부터 센 분). 아침부터 비면 null */
    val freeFromMinute: Int? = null,

    /** 이 시각 전까지 빈다. 밤까지 비면 null */
    val freeUntilMinute: Int? = null,
)

/** 약속에 부른 친구. 친구를 끊으면 함께 지워진다 */
@Entity
@Table(
    name = "meetup_guests",
    uniqueConstraints = [UniqueConstraint(name = "uk_meetup_guests_meetup_friendship", columnNames = ["meetup_id", "friendship_id"])],
    indexes = [Index(name = "idx_meetup_guests_friendship", columnList = "friendship_id")],
)
class MeetupGuest(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meetup_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val meetup: Meetup,

    /** 물어본 사람의 친구 목록에 있는 행 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "friendship_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val friendship: Friendship,
) {
    /** 아직 답하지 않았으면 null */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    var answer: MeetupAnswer? = null
}

enum class MeetupAnswer {
    YES,
    NO,
}
