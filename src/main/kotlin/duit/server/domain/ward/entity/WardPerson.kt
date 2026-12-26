package duit.server.domain.ward.entity

import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction

/**
 * 근무표에 적힌 사람. 아직 들어오지 않은 사람은 가린 이름만 보이고, 온전한 이름은 저장하지도 로그에 적지도 않는다.
 *
 * [nameHash] 는 다음 달 근무표나 들어오려는 사람의 이름이 이 사람인지 볼 때만 쓴다 ([duit.server.domain.ward.service.WardNames])
 */
@Entity
@Table(
    name = "ward_people",
    uniqueConstraints = [
        UniqueConstraint(name = "uk_ward_people_name", columnNames = ["ward_id", "name_hash"]),
        UniqueConstraint(name = "uk_ward_people_member", columnNames = ["member_id"]),
    ],
)
class WardPerson(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val ward: Ward,

    @Column(nullable = false, updatable = false, length = NAME_LENGTH)
    val maskedName: String,

    @Column(nullable = false, updatable = false, length = NAME_HASH_LENGTH)
    val nameHash: String,

    /** 이 사람으로 들어온 회원. 병동에서 나가거나 탈퇴하면 이 행과 근무표의 그 줄도 함께 지워진다 */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    var member: WardMember? = null,
) {
    companion object {
        const val NAME_LENGTH = 20
        const val NAME_HASH_LENGTH = 64
    }
}
