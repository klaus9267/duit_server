package duit.server.domain.common.link

import java.security.SecureRandom
import java.util.Base64

/** 주소에 넣는 추측할 수 없는 값 */
object RandomTokens {
    private val random = SecureRandom()

    /** 128비트 난수 (URL-safe Base64, 22자) */
    fun next(): String = ByteArray(16).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    /** 사람이 부르거나 폰끼리 주고받는 짧은 번호 */
    fun code(length: Int, alphabet: String): String = String(CharArray(length) { alphabet[random.nextInt(alphabet.length)] })
}
