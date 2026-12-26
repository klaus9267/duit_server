package duit.server.domain.deadline.dto

import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

@Schema(description = "마감 알림 설정")
data class DeadlineAlarmSettingsResponse(
    @field:Schema(description = "마감 며칠 전에 알릴지 (7, 3, 1, 0 중에서. 0 은 마감 당일). 비어 있으면 마감 알림을 보내지 않는다", example = "[3, 1]")
    val daysBefore: List<Int>,

    @field:Schema(description = "마감 알림을 보내는 시각 (9, 12, 20)", example = "9")
    val hour: Int,

    @field:Schema(description = "접수를 시작하는 날 아침 9시에 알릴지", example = "true")
    val applicationStart: Boolean,

    @field:Schema(description = "마감일이나 지원 자격이 바뀌면 알릴지", example = "true")
    val postingChanged: Boolean,
) {
    companion object {
        fun from(preference: DeadlineAlarmPreference) = DeadlineAlarmSettingsResponse(
            daysBefore = preference.daysBefore.sortedDescending(),
            hour = preference.hour,
            applicationStart = preference.applicationStart,
            postingChanged = preference.postingChanged,
        )
    }
}

@Schema(description = "마감 알림 설정 저장. 네 값을 모두 보낸다")
data class DeadlineAlarmSettingsRequest(
    @field:NotNull(message = "daysBefore 는 필수입니다")
    @field:Size(max = 10, message = "daysBefore 는 10개까지 보낼 수 있습니다")
    @field:Schema(description = "마감 며칠 전에 알릴지 (7, 3, 1, 0 중에서). 빈 목록이면 끈다. 같은 값은 한 번으로 본다", example = "[3, 1]")
    val daysBefore: List<Int?>?,

    @field:NotNull(message = "hour 는 필수입니다")
    @field:Schema(description = "마감 알림을 보내는 시각 (9, 12, 20)", example = "9")
    val hour: Int?,

    @field:NotNull(message = "applicationStart 는 필수입니다")
    @field:Schema(description = "접수를 시작하는 날 아침 9시에 알릴지", example = "true")
    val applicationStart: Boolean?,

    @field:NotNull(message = "postingChanged 는 필수입니다")
    @field:Schema(description = "마감일이나 지원 자격이 바뀌면 알릴지", example = "true")
    val postingChanged: Boolean?,
) {
    fun toPreference(): DeadlineAlarmPreference {
        val days = daysBefore!!.toSet()
        require(days.all { it in DeadlineAlarmPreference.DAYS_BEFORE }) { "알림 받을 날은 일주일 전, 3일 전, 하루 전, 당일 중에서 골라 주세요" }
        require(hour in DeadlineAlarmPreference.HOURS) { "알림 받을 시각은 오전 9시, 낮 12시, 저녁 8시 중에서 골라 주세요" }
        return DeadlineAlarmPreference(
            daysBefore = days.filterNotNull().toSet(),
            hour = hour!!,
            applicationStart = applicationStart!!,
            postingChanged = postingChanged!!,
        )
    }
}
