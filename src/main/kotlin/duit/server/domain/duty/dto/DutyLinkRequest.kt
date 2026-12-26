package duit.server.domain.duty.dto

import io.swagger.v3.oas.annotations.media.Schema

data class DutyLinkRequest(
    @field:Schema(description = "지난 근무 숨기기. true 면 오늘부터, false 면 이번 달 1일부터 보인다")
    val hidesPast: Boolean,

    @field:Schema(description = "나이트 뒤 자는 시간도 함께 보이기")
    val showsSleep: Boolean,
)
