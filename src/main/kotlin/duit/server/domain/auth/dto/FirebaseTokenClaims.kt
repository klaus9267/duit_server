package duit.server.domain.auth.dto

data class FirebaseTokenClaims(
    val uid: String,
    val name: String?,
    val claims: Map<String, Any>
) {
    /** 사람이 소셜 로그인을 한 시각 (epoch 초). 앱이 저장해 둔 로그인으로 토큰을 새로 받아도 그대로다 */
    val authTime: Long?
        get() = (claims["auth_time"] as? Number)?.toLong()
}
