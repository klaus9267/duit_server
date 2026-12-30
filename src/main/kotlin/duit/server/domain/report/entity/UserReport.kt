package duit.server.domain.report.entity

import duit.server.domain.profile.entity.PublicProfile
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDateTime

/** 사람을 신고한 것. 관리자가 확인하고 결과를 신고한 사람에게 알린다 */
@Entity
@Table(
    name = "user_reports",
    indexes = [
        Index(name = "idx_user_reports_status", columnList = "status, id"),
        Index(name = "idx_user_reports_reporter", columnList = "reporter_id"),
        Index(name = "idx_user_reports_reported", columnList = "reported_id"),
    ],
)
class UserReport(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    /** 신고한 사람. 탈퇴하면 비우고 신고는 남긴다 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    val reporter: User?,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reported_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val reported: User,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    val reason: UserReportReason,

    /** 신고할 때 보인 이름. 그 뒤에 이름을 바꿔도 무엇을 신고했는지 알 수 있다 */
    @Column(nullable = false, updatable = false, length = REPORTED_NAME_LENGTH)
    val reportedName: String,

    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime,
) {
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: UserReportStatus = UserReportStatus.RECEIVED
        protected set

    var handledAt: LocalDateTime? = null
        protected set

    fun handle(result: UserReportStatus, now: LocalDateTime) {
        require(result != UserReportStatus.RECEIVED) { "처리한 결과를 골라 주세요" }
        check(status == UserReportStatus.RECEIVED) { "이미 처리한 신고입니다" }
        status = result
        handledAt = now
    }

    companion object {
        /** 이름을 정하지 않은 사람은 닉네임으로 보인다. 소셜 로그인에서 온 닉네임은 [PublicProfile.NAME_LENGTH] 보다 길 수 있다 */
        const val REPORTED_NAME_LENGTH = 255
    }
}

enum class UserReportReason {
    /** 불쾌한 이름이나 사진 */
    OFFENSIVE_PROFILE,

    /** 괴롭히는 말 */
    HARASSMENT,

    /** 다른 사람인 척 */
    IMPERSONATION,
}

enum class UserReportStatus {
    RECEIVED,

    /** 확인하고 조치했다 */
    ACTION_TAKEN,

    /** 확인했지만 문제를 찾지 못했다 */
    NO_VIOLATION,
}
