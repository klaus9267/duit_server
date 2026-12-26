package duit.server.domain.duty.dto

import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.service.SharedDuties
import duit.server.domain.duty.service.SharedDuty
import duit.server.domain.duty.service.SleepTime
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "그 사람이 보여 주는 근무 하나와 그 근무를 한 날들")
data class SharedDutyResponse(
    @field:Schema(description = "근무의 뜻. 쉬는 날은 OFF 나 LEAVE 이고 아래의 글자·이름·시각이 없다")
    val kind: DutyKind,

    @field:Schema(description = "달력 칸에 보이는 글자", example = "D", nullable = true)
    val letter: String?,

    @field:Schema(description = "근무 이름", example = "데이", nullable = true)
    val name: String?,

    @field:Schema(description = "시작 시각 (0시부터 센 분)", example = "420", nullable = true)
    val startMinute: Int?,

    @field:Schema(description = "끝나는 시각. 시작보다 이르면 다음 날이다", example = "900", nullable = true)
    val endMinute: Int?,

    @field:Schema(description = "반차처럼 하루의 일부만 쉬는 날이면 true")
    val partial: Boolean,

    @field:Schema(description = "나이트를 마친 다음 날이라 이 시각부터 비는 쉬는 날. 아침부터 비면 null", example = "840", nullable = true)
    val freeFromMinute: Int?,

    @field:Schema(description = "이 근무를 한 날 (날짜순)")
    val dates: List<LocalDate>,
) {
    companion object {
        fun listOf(shared: SharedDuties): List<SharedDutyResponse> = shared.duties.map { (duty, dates) -> from(duty, dates) }

        private fun from(duty: SharedDuty, dates: List<LocalDate>) = SharedDutyResponse(
            kind = duty.kind,
            letter = duty.letter,
            name = duty.name,
            startMinute = duty.startMinute,
            endMinute = duty.endMinute,
            partial = duty.partial,
            freeFromMinute = duty.freeFromMinute,
            dates = dates,
        )
    }
}

@Schema(description = "나이트를 마치고 자는 시간과 그날들")
data class SharedSleepResponse(
    @field:Schema(description = "자기 시작하는 시각 (0시부터 센 분)", example = "420")
    val startMinute: Int,

    @field:Schema(description = "일어나는 시각. 1440 이상이면 다음 날이다", example = "840")
    val endMinute: Int,

    @field:Schema(description = "이렇게 자는 날 (날짜순)")
    val dates: List<LocalDate>,
) {
    companion object {
        fun listOf(shared: SharedDuties): List<SharedSleepResponse> = shared.sleeps.map { (sleep, dates) -> from(sleep, dates) }

        private fun from(sleep: SleepTime, dates: List<LocalDate>) =
            SharedSleepResponse(sleep.startMinute, sleep.endMinute, dates)
    }
}
