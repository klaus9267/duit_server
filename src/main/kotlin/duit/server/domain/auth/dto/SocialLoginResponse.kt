package duit.server.domain.auth.dto

import duit.server.domain.user.dto.UserResponse
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "기기 로그인 응답")
data class SocialLoginResponse(
    @field:Schema(description = "JWT 액세스 토큰", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6...")
    val accessToken: String,

    @field:Schema(description = "사용자 정보")
    val user: UserResponse,

    @field:Schema(description = "신규 가입 여부", example = "true")
    val isNewUser: Boolean,

    @field:Schema(description = "이 기기의 ID. 기기 목록(GET /api/v1/devices)의 id 와 같다", example = "12")
    val deviceId: Long,
)
