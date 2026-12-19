package duit.server.domain.admin.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

data class AdminLoginVerifyRequest(
    @field:NotBlank(message = "확인 토큰은 필수입니다")
    @field:Size(max = 100, message = "확인 토큰이 올바르지 않습니다")
    @field:Schema(description = "로그인 응답의 challengeToken")
    val challengeToken: String,

    @field:Pattern(regexp = "\\d{6}", message = "인증 코드는 숫자 6자리입니다")
    @field:Schema(description = "Discord 로 받은 6자리 인증 코드", example = "123456")
    val code: String,
)
