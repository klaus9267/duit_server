package duit.server.domain.wake.dto

import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.wake.entity.WakeAlarmKind
import duit.server.domain.wake.entity.WakePhone
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

data class WakeAlarmsResponse(
    @field:Schema(description = "알람을 울리는 폰. 알람을 맡긴 폰이 없거나 그 폰이 로그아웃했으면 null 이고 알람도 비어 있다", nullable = true)
    val phone: WakePhoneResponse?,

    @field:Schema(description = "폰이 맡긴 알람 (먼저 울리는 것부터). 울린 지 12시간이 안 된 것도 준다")
    val alarms: List<WakeAlarmResponse>,
) {
    companion object {
        val NONE = WakeAlarmsResponse(phone = null, alarms = emptyList())
    }
}

data class WakePhoneResponse(
    @field:Schema(description = "기기 목록에 보이는 이름", example = "하린의 iPhone")
    val name: String,

    @field:Schema(description = "어떤 폰인지", example = "IPHONE")
    val platform: DevicePlatform,

    @field:Schema(description = "마지막으로 알람을 맡긴 때 (epoch 밀리초)", example = "1798376400000")
    val confirmedAt: Long,

    @field:Schema(description = "지금의 근무와 알람 설정으로 맞춘 알람인지. false 면 바뀐 것을 폰이 아직 받지 못했다")
    val upToDate: Boolean,

    @field:Schema(description = "폰이 살핀 결과. 살핀 적이 없으면 null", nullable = true)
    val check: WakePhoneCheck?,
) {
    companion object {
        fun from(phone: WakePhone, upToDate: Boolean, check: WakePhoneCheck?) = WakePhoneResponse(
            name = phone.loginDevice.name,
            platform = phone.loginDevice.platform,
            confirmedAt = phone.confirmedAt.toEpochMillis(),
            upToDate = upToDate,
            check = check,
        )
    }
}

data class WakeAlarmResponse(
    @field:Schema(description = "어느 근무 때문에 울리는지 (근무를 시작하는 날)", example = "2026-12-28")
    val dutyDate: LocalDate,

    @field:Schema(description = KIND_DESCRIPTION)
    val kind: WakeAlarmKind,

    @field:Schema(description = "울릴 시각 (epoch 밀리초)", example = "1798401600000")
    val ringsAt: Long,

    @field:Schema(description = "일어났다고 답한 때 (epoch 밀리초). 있으면 남은 예비 알람을 울리지 않는다", nullable = true)
    val awakeAt: Long?,
) {
    companion object {
        fun from(alarm: WakeAlarm) =
            WakeAlarmResponse(alarm.dutyDate, alarm.kind, alarm.ringsAt.toEpochMillis(), alarm.awakeAt?.toEpochMillis())
    }
}
