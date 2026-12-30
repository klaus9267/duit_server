package duit.server.domain.report.dto

import duit.server.domain.report.entity.UserReportStatus
import io.swagger.v3.oas.annotations.media.Schema

data class UserReportHandleRequest(
    @field:Schema(description = "ACTION_TAKEN = 조치했다, NO_VIOLATION = 문제를 찾지 못했다", example = "ACTION_TAKEN")
    val result: UserReportStatus,

    @field:Schema(description = "신고된 사람의 이름을 ‘이름 없음’ 으로 바꾼다. 본인이 다시 정할 수 있다")
    val resetName: Boolean = false,
)
