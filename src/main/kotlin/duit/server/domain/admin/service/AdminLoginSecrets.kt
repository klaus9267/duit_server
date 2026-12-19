package duit.server.domain.admin.service

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** 관리자 로그인 2단계 인증의 난수와 해시. DB 에는 토큰·코드 원문을 두지 않는다 */
object AdminLoginSecrets {
    private val random = SecureRandom()

    /** 확인 토큰·기기 토큰: 256비트 난수 (URL-safe Base64, 43자) */
    fun newToken(): String =
        ByteArray(32).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    /** Discord 로 보내는 6자리 인증 코드 */
    fun newCode(): String = random.nextInt(1_000_000).toString().padStart(6, '0')

    fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(StandardCharsets.UTF_8)).toHex()

    /** 확인 토큰을 키로 한 HMAC. DB 가 새어도 확인 토큰 없이는 코드를 맞춰 볼 수 없다 */
    fun codeHash(challengeToken: String, code: String): String =
        Mac.getInstance(HMAC).apply { init(SecretKeySpec(challengeToken.toByteArray(StandardCharsets.UTF_8), HMAC)) }
            .doFinal(code.toByteArray(StandardCharsets.UTF_8))
            .toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private const val HMAC = "HmacSHA256"
}
