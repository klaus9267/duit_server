package duit.server.domain.auth.dto

/** 관리자 로그인 요청을 보낸 쪽. 실패 집계·인증 코드 메시지·로그인 알림에 쓴다 */
data class LoginClient(
    val ip: String,
    val userAgent: String?,
)
