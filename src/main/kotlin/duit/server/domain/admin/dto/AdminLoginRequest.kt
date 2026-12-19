package duit.server.domain.admin.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class AdminLoginRequest(
    @field:NotBlank(message = "관리자 ID는 필수입니다")
    @field:Schema(description = "관리자 ID", example = "admin")
    val adminId: String,

    @field:NotBlank(message = "비밀번호는 필수입니다")
    @field:Schema(description = "비밀번호")
    val password: String,

    @field:Size(max = 100, message = "기기 토큰이 올바르지 않습니다")
    @field:Schema(description = "인증 코드 확인 응답으로 받은 기기 토큰. 유효하면 인증 코드 없이 로그인한다", nullable = true)
    val deviceToken: String? = null,
)
