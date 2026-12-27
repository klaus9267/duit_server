package duit.server.domain.wake.dto

import duit.server.domain.wake.entity.WakeAlarmKind
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.time.LocalDate

private const val DUTY_DATE_DESCRIPTION = "어느 근무 때문에 울리는지. 근무를 시작하는 날이라 나이트 뒤의 알람도 나이트에 들어간 날을 적는다"
internal const val KIND_DESCRIPTION = "WAKE = 출근 전, NAP = 나이트 전 낮잠, AFTER_NIGHT = 나이트 뒤"

@Schema(description = "폰이 울리기로 한 알람 모두")
data class WakeAlarmsRequest(
    @field:Schema(description = "이 알람을 셈한 근무까지 받은 cursor (`POST /api/v1/sync` 가 준 것)", nullable = true)
    val cursor: String? = null,

    @field:Positive(message = "sentAt 에는 보내는 시각을 적어야 합니다")
    @field:Schema(description = "보내는 폰의 지금 시각 (epoch 밀리초). 폰에서 이미 울린 알람인지 폰의 시계로 본다", example = "1798376400000")
    val sentAt: Long,

    @field:Valid
    @field:Size(max = MAX_ALARMS, message = "알람은 {max}개까지 맡길 수 있습니다")
    @field:Schema(description = "앞으로 울릴 알람. 예비 알람과 미룬 알람은 넣지 않는다")
    val alarms: List<WakeAlarmRequest>,

    @field:Valid
    @field:Schema(description = "알람이 제대로 울릴 수 있는지 폰이 살핀 결과. 살핀 적이 없으면 null", nullable = true)
    val check: WakePhoneCheck? = null,
) {
    companion object {
        /** 두 달 치. 나이트가 하루걸러 있어도 하루에 하나 반이다 */
        const val MAX_ALARMS = 100
    }
}

data class WakeAlarmRequest(
    @field:Schema(description = DUTY_DATE_DESCRIPTION, example = "2026-12-28")
    val dutyDate: LocalDate,

    @field:Schema(description = KIND_DESCRIPTION)
    val kind: WakeAlarmKind,

    @field:Schema(description = "울릴 시각 (epoch 밀리초)", example = "1798401600000")
    val ringsAt: Long,
)

data class WakeAnswerRequest(
    @field:Schema(description = DUTY_DATE_DESCRIPTION, example = "2026-12-28")
    val dutyDate: LocalDate,

    @field:Schema(description = KIND_DESCRIPTION)
    val kind: WakeAlarmKind,

    @field:Positive(message = "ringsAt 에는 답하는 알람의 시각을 적어야 합니다")
    @field:Schema(description = "답하는 알람이 울리는 시각 (epoch 밀리초). 그사이 다른 시각으로 옮긴 알람을 끄지 않으려고 적는다", example = "1798401600000")
    val ringsAt: Long,

    @field:Schema(description = "일어났다고 누른 때 (epoch 밀리초). 인터넷이 끊겨 늦게 보낼 때 적는다. 없으면 지금", nullable = true)
    val awakeAt: Long? = null,
)
