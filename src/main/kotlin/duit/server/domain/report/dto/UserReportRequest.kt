package duit.server.domain.report.dto

import duit.server.domain.friend.dto.PersonReference
import duit.server.domain.report.entity.UserReportReason
import io.swagger.v3.oas.annotations.media.Schema

data class UserReportRequest(
    @field:Schema(description = "신고할 사람")
    val person: PersonReference,

    @field:Schema(description = "OFFENSIVE_PROFILE = 불쾌한 이름이나 사진, HARASSMENT = 괴롭히는 말, IMPERSONATION = 다른 사람인 척")
    val reason: UserReportReason,
)
