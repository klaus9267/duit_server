package duit.server.domain.duty.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction

/** 앱 없이 [user] 의 근무를 보는 링크. 한 사람에 하나이고, 닫으면 행을 지운다. 다시 열면 주소가 바뀐다 */
@Entity
@Table(
    name = "duty_links",
    uniqueConstraints = [UniqueConstraint(name = "uk_duty_links_token", columnNames = ["token"])],
)
class DutyLink(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    /** 주소에 들어가는 추측할 수 없는 값 */
    @Column(nullable = false, updatable = false, length = TOKEN_LENGTH)
    val token: String,

    /** 오늘부터만 보인다. false 면 이번 달 1일부터 보인다 */
    @Column(nullable = false)
    var hidesPast: Boolean,

    /** 나이트 뒤 자는 시간도 보인다 */
    @Column(nullable = false)
    var showsSleep: Boolean,
) {
    @Id
    val userId: Long? = null

    companion object {
        const val TOKEN_LENGTH = 32
    }
}
