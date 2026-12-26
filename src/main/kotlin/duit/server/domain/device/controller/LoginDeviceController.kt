package duit.server.domain.device.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.device.dto.LoginDeviceResponse
import duit.server.domain.device.service.LoginDeviceService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/devices")
@Tag(name = "Login Device", description = "로그인한 기기")
class LoginDeviceController(
    private val loginDeviceService: LoginDeviceService,
) {

    @GetMapping
    @Operation(
        summary = "로그인한 기기 목록",
        description = "지금 로그인해 있는 내 기기. 지금 기기(current)가 맨 앞이고 나머지는 최근에 연 순서다. " +
            "기기 정보를 보내지 않는 앱(`/api/v1/auth/social` 로 로그인)은 나오지 않는다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getDevices(): List<LoginDeviceResponse> = loginDeviceService.getDevices()

    @DeleteMapping("/{deviceId}")
    @Operation(
        summary = "기기 로그아웃",
        description = "그 기기의 토큰은 바로 쓸 수 없게 되고(401 DEVICE_SIGNED_OUT) 푸시도 가지 않는다. " +
            "저장해 둔 소셜 로그인으로도 다시 들어올 수 없고, 사람이 새로 로그인해야 한다. 이미 로그아웃한 기기여도 204",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun signOut(@PathVariable deviceId: Long) = loginDeviceService.signOut(deviceId)

    @DeleteMapping("/current")
    @Operation(summary = "지금 기기 로그아웃", description = "이 요청을 보낸 기기에서 로그아웃한다. 푸시 토큰도 함께 지운다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun signOutCurrent() = loginDeviceService.signOutCurrent()
}
