package duit.server.domain.admin.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "관리자 로그인 응답. 신뢰 기기면 accessToken 을, 아니면 인증 코드 확인에 쓸 challengeToken 을 준다")
data class AdminLoginResponse(
    @field:Schema(description = "관리자 액세스 토큰. 인증 코드 확인이 필요하면 null", nullable = true)
    val accessToken: String?,

    @field:Schema(description = "true 면 Discord 로 보낸 6자리 인증 코드를 POST /api/v1/admin/auth/login/verify 로 확인해야 한다")
    val verificationRequired: Boolean,

    @field:Schema(description = "인증 코드 확인 요청에 그대로 보내는 값. 인증 코드가 필요할 때만 있다", nullable = true)
    val challengeToken: String?,

    @field:Schema(description = "인증 코드 유효 시간(초). 인증 코드가 필요할 때만 있다", nullable = true, example = "300")
    val expiresInSeconds: Long?,
) {
    companion object {
        fun authenticated(accessToken: String) =
            AdminLoginResponse(accessToken = accessToken, verificationRequired = false, challengeToken = null, expiresInSeconds = null)

        fun verificationRequired(challengeToken: String, expiresInSeconds: Long) =
            AdminLoginResponse(accessToken = null, verificationRequired = true, challengeToken = challengeToken, expiresInSeconds = expiresInSeconds)
    }
}
