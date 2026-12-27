package duit.server.domain.wake.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.wake.dto.WakeAlarmsRequest
import duit.server.domain.wake.dto.WakeAlarmsResponse
import duit.server.domain.wake.dto.WakeAnswerRequest
import duit.server.domain.wake.service.WakeAlarmService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/wake")
@Tag(name = "Wake Alarm", description = "폰이 맡긴 알람과 일어났다는 답")
class WakeAlarmController(
    private val wakeAlarmService: WakeAlarmService,
) {

    @GetMapping("/alarms")
    @Operation(
        summary = "폰이 울리기로 한 알람",
        description = "태블릿이 폰의 알람을 보여 주고, 폰이 다른 기기에서 이미 일어났다고 답했는지 볼 때 부른다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getAlarms(): WakeAlarmsResponse = wakeAlarmService.getAlarms()

    @PutMapping("/alarms")
    @Operation(
        summary = "알람 맡기기",
        description = "폰이 앞으로 울릴 알람을 통째로 보낸다. 근무나 알람 설정을 보내거나 받은 동기화가 끝날 때마다, 알람이 그대로여도 보낸다. " +
            "마지막으로 보낸 폰이 알람을 울리는 폰이 된다. 폰이 아니면 400, 기기 정보 없이 로그인한 앱이면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun replaceAlarms(@Valid @RequestBody request: WakeAlarmsRequest) = wakeAlarmService.replace(request)

    @PostMapping("/awake")
    @Operation(
        summary = "일어났다고 답하기",
        description = "어느 기기에서든 부른다. 폰에 남은 예비 알람과 태블릿이 멈추고, 깨워 주기로 한 사람에게 알렸으면 일어났다고 다시 알린다. " +
            "처음 답한 것만 남는다. 맡긴 적이 없거나 그사이 다른 시각으로 옮긴 알람이면 아무것도 바꾸지 않고 204, " +
            "울리려면 12시간 넘게 남은 알람이면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun answer(@Valid @RequestBody request: WakeAnswerRequest) = wakeAlarmService.answer(request)
}
