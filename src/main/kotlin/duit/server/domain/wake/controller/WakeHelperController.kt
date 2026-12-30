package duit.server.domain.wake.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.wake.dto.MyWakeHelperResponse
import duit.server.domain.wake.dto.WakeHelperRequest
import duit.server.domain.wake.dto.WakeRequestResponse
import duit.server.domain.wake.service.WakeHelperService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/wake")
@Tag(name = "Wake Helper", description = "알람에 답이 없으면 깨워 줄 사람")
class WakeHelperController(
    private val wakeHelperService: WakeHelperService,
) {

    @GetMapping("/helper")
    @Operation(summary = "깨워 달라고 부탁해 둔 사람")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getHelper(): MyWakeHelperResponse = wakeHelperService.getHelper()

    @PutMapping("/helper")
    @Operation(
        summary = "깨워 달라고 부탁하기",
        description = "친구나 같은 병동 사람 한 명에게 부탁한다. 상대가 받아 줘야 켜지고, 앞서 다른 사람에게 한 부탁은 거둔다. " +
            "이제 아는 사이가 아니면 404, 내가 차단한 사람이면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun chooseHelper(@RequestBody request: WakeHelperRequest): MyWakeHelperResponse = wakeHelperService.choose(request)

    @DeleteMapping("/helper")
    @Operation(summary = "부탁 거두기", description = "상대에게 알리지 않는다. 부탁해 둔 사람이 없어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun releaseHelper() = wakeHelperService.release()

    @GetMapping("/requests")
    @Operation(summary = "나에게 깨워 달라고 한 사람들", description = "최근 것부터. 거절한 것과 상대가 거둔 것은 빠진다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getRequests(): List<WakeRequestResponse> = wakeHelperService.getRequests()

    @PostMapping("/requests/{requestId}/accept")
    @Operation(summary = "깨워 주기로 하기", description = "상대가 그사이 거둔 부탁이면 404. 방금 거절한 것을 되돌릴 때도 부른다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun acceptRequest(@PathVariable requestId: Long) = wakeHelperService.accept(requestId)

    @DeleteMapping("/requests/{requestId}")
    @Operation(
        summary = "부탁 거절하기, 깨워 주기 그만두기",
        description = "거절은 상대에게 알리지 않고, 깨워 주기로 했다가 그만두면 상대에게 알린다. " +
            "그만둔 부탁은 없어지고, 다시 부탁받으면 번호가 달라진다. 이미 없는 부탁이어도 204",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun declineRequest(@PathVariable requestId: Long) = wakeHelperService.decline(requestId)
}
