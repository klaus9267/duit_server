package duit.server.domain.device.dto

import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "로그인한 기기")
data class LoginDeviceResponse(
    @field:Schema(description = "기기 ID", example = "12")
    val id: Long,

    @field:Schema(description = "기기 이름", example = "iPhone 16")
    val name: String,

    @field:Schema(description = "기기 종류")
    val platform: DevicePlatform,

    @field:Schema(description = "앱 버전", example = "1.8.0", nullable = true)
    val appVersion: String?,

    @field:Schema(description = "마지막으로 앱을 연 시각", example = "2026-12-26T08:10:00")
    val openedAt: LocalDateTime,

    @field:Schema(description = "지금 요청을 보낸 기기인지")
    val current: Boolean,
) {
    companion object {
        fun from(device: LoginDevice, currentDeviceId: Long?) = LoginDeviceResponse(
            id = device.id!!,
            name = device.name,
            platform = device.platform,
            appVersion = device.appVersion,
            openedAt = device.openedAt,
            current = device.id == currentDeviceId,
        )
    }
}
