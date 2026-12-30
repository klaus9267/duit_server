package duit.server.domain.auth.dto

import duit.server.domain.device.dto.LoginDeviceRequest
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank

@Schema(description = "소셜 로그인 요청")
data class SocialLoginRequest(
    @field:NotBlank(message = "ID 토큰은 필수입니다")
    @field:Schema(description = "Firebase ID 토큰", example = "eyJhbGciOiJSUzI1NiIsImtpZCI6...")
    val idToken: String,

    @field:Valid
    val device: LoginDeviceRequest,

    @field:Schema(description = "사람이 앱을 열면서 로그인했으면 true. 화면 없이 도는 동안의 로그인이면 false (마지막으로 연 시각이 바뀌지 않는다)")
    val opened: Boolean = true,
)
