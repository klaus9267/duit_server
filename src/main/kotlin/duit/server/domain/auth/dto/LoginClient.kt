package duit.server.domain.auth.dto

/** 로그인 요청을 보낸 쪽. 관리자 로그인 알림에 쓴다 */
data class LoginClient(
    val ip: String,
    val userAgent: String?,
)
