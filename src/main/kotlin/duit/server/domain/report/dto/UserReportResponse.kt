package duit.server.domain.report.dto

import duit.server.domain.report.entity.UserReport
import duit.server.domain.report.entity.UserReportReason
import duit.server.domain.report.entity.UserReportStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "신고 (관리자용)")
data class UserReportResponse(
    @field:Schema(description = "신고 번호", example = "12")
    val id: Long,

    val reason: UserReportReason,

    val status: UserReportStatus,

    @field:Schema(description = "신고된 회원")
    val reportedUserId: Long,

    @field:Schema(description = "신고할 때 보인 이름")
    val reportedName: String,

    @field:Schema(description = "지금 보이는 이름")
    val currentName: String?,

    @field:Schema(description = "이 회원이 지금까지 신고된 횟수 (이 신고 포함)")
    val reportedCount: Long,

    @field:Schema(description = "신고한 회원. 탈퇴했으면 null", nullable = true)
    val reporterUserId: Long?,

    val createdAt: LocalDateTime,

    @field:Schema(nullable = true)
    val handledAt: LocalDateTime?,
) {
    companion object {
        fun from(report: UserReport, currentName: String?, reportedCount: Long) = UserReportResponse(
            id = report.id!!,
            reason = report.reason,
            status = report.status,
            reportedUserId = report.reported.id!!,
            reportedName = report.reportedName,
            currentName = currentName,
            reportedCount = reportedCount,
            reporterUserId = report.reporter?.id,
            createdAt = report.createdAt,
            handledAt = report.handledAt,
        )
    }
}
