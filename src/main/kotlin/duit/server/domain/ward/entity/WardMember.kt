package duit.server.domain.ward.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDate
import java.time.LocalDateTime

/** 병동에 들어온 사람. 앱은 사람을 회원 번호가 아니라 이 행의 [id] 로 가리키고, 내 병동 여럿도 거기서의 내 [id] 로 가른다 */
@Entity
@Table(
    name = "ward_members",
    uniqueConstraints = [UniqueConstraint(name = "uk_ward_members_user_ward", columnNames = ["user_id", "ward_id"])],
    indexes = [Index(name = "idx_ward_members_ward", columnList = "ward_id")],
)
class WardMember(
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

    /** 병동에서 보이는 이름. 근무표에 적힌 자기 이름을 스스로 넣은 것이다 */
    @Column(nullable = false, length = WardPerson.NAME_LENGTH)
    var name: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var visibility: WardVisibility,

    /** 병동을 맡은 사람 ([owner]) */
    @Column(nullable = false)
    var owner: Boolean = false,

    @Column(nullable = false, updatable = false)
    val joinedAt: LocalDateTime,
) {
    /** 병동을 맡은 사람이 근무표를 올려도 된다고 했다 */
    @Column(nullable = false)
    var uploader: Boolean = false

    /** 새 근무표가 올라오면 알려 준다 */
    @Column(nullable = false)
    var rosterAlarm: Boolean = true

    /** @param isOwner 병동을 맡은 사람인지 ([owner]) */
    fun canUpload(rules: WardRules, isOwner: Boolean): Boolean = rules.openUpload || isOwner || uploader

    /** 이날부터의 내 근무가 병동에 보인다 */
    fun visibleFrom(today: LocalDate): LocalDate = when (visibility) {
        WardVisibility.JOINED_MONTH -> joinedAt.toLocalDate().withDayOfMonth(1)
        WardVisibility.TODAY -> today
        WardVisibility.ALL -> LocalDate.MIN
    }
}

/** 내 근무를 병동에 언제부터 보여 줄지 */
enum class WardVisibility {
    /** 들어온 달부터 */
    JOINED_MONTH,

    /** 오늘부터. 날이 지나면 지난 근무는 보이지 않는다 */
    TODAY,

    /** 예전 것도 */
    ALL,
}

/** 병동을 맡은 사람. 맡은 사람이 탈퇴했으면 가장 먼저 들어온 사람이 맡는다. 들어온 순서로 정렬된 목록에서 부른다 */
fun List<WardMember>.owner(): WardMember = firstOrNull { it.owner } ?: first()
