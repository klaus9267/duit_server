package duit.server.domain.profile.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction

/**
 * 친구와 병동 사람에게 보이는 나. 닉네임은 서로 겹칠 수 없어 뒤에 숫자가 붙기도 하므로 이름을 따로 둔다.
 *
 * 이 행은 사람과 사람 사이의 일(친구, 요청, 차단)을 바꾸는 요청을 한 줄로 세우는 잠금이기도 하다
 * ([duit.server.domain.profile.service.PeopleTransaction])
 */
@Entity
@Table(name = "public_profiles")
class PublicProfile(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    /** 정하지 않았으면 null 이고, 그때는 닉네임을 보여 준다 */
    @Column(length = NAME_LENGTH)
    var name: String? = null,
) {
    @Id
    val userId: Long? = null

    companion object {
        const val NAME_LENGTH = 20
    }
}
