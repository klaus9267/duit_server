package duit.server.domain.admin.dto

import io.swagger.v3.oas.annotations.media.Schema

data class AdminLoginVerifyResponse(
    @field:Schema(description = "관리자 액세스 토큰")
    val accessToken: String,

    @field:Schema(description = "이 브라우저를 신뢰 기기로 기억하는 토큰. 다음 로그인 요청의 deviceToken 으로 보내면 30일 동안 인증 코드 없이 로그인한다")
    val deviceToken: String,
)
