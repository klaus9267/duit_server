package duit.server.domain.friend.dto

import duit.server.domain.duty.service.SharedDuties
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "쉬는 날 링크를 연 사람에게 보이는 것. 근무 글자와 이름, 휴가인지는 없다")
data class DaysOffResponse(
    @field:Schema(description = "링크를 만든 사람의 이름", example = "강채린")
    val ownerName: String,

    @field:Schema(description = "내일부터 2주 안의 쉬는 날 (날짜순). 근무표가 없는 날은 빠진다")
    val daysOff: List<DayOffResponse>,
) {
    companion object {
        fun from(ownerName: String, shared: SharedDuties) = DaysOffResponse(
            ownerName = ownerName,
            daysOff = shared.duties
                .flatMap { (duty, dates) -> dates.map { DayOffResponse(it, duty.freeFromMinute, duty.partial) } }
                .sortedBy(DayOffResponse::date),
        )
    }
}

@Schema(description = "쉬는 날 하루")
data class DayOffResponse(
    val date: LocalDate,

    @field:Schema(description = "나이트를 마친 다음 날이라 이 시각부터 빈다 (0시부터 센 분). 아침부터 비면 null", example = "840", nullable = true)
    val freeFromMinute: Int?,

    @field:Schema(description = "반차처럼 하루의 일부만 쉬는 날이면 true")
    val partial: Boolean,
)
