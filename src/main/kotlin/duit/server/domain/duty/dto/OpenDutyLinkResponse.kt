package duit.server.domain.duty.dto

import duit.server.domain.duty.service.SharedDuties
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "근무 링크를 연 사람에게 보이는 것")
data class OpenDutyLinkResponse(
    @field:Schema(description = "링크를 만든 사람의 이름", example = "강채린")
    val ownerName: String,

    @field:Schema(description = "보이는 첫날. 오늘이거나 이번 달 1일이다")
    val from: LocalDate,

    @field:Schema(description = "보이는 마지막 날. 다음 달 말일이다")
    val to: LocalDate,

    @field:Schema(description = "근무마다 묶은 날짜. 근무표가 없는 날은 빠진다")
    val duties: List<SharedDutyResponse>,

    @field:Schema(description = "나이트를 마치고 자는 시간. 주인이 보여 주지 않으면 비어 있다")
    val sleeps: List<SharedSleepResponse>,
) {
    companion object {
        fun from(ownerName: String, from: LocalDate, to: LocalDate, shared: SharedDuties) = OpenDutyLinkResponse(
            ownerName = ownerName,
            from = from,
            to = to,
            duties = SharedDutyResponse.listOf(shared),
            sleeps = SharedSleepResponse.listOf(shared),
        )
    }
}
