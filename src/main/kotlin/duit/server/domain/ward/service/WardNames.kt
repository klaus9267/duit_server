package duit.server.domain.ward.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.domain.common.extensions.tidied
import duit.server.domain.ward.entity.WardPerson
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.text.Normalizer
import java.util.HexFormat
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 근무표에 적힌 이름을 다룬다. 온전한 이름은 요청을 처리하는 동안에만 있고, 가린 이름과 되돌릴 수 없는 값만 남는다.
 *
 * 키를 바꾸면 이미 올린 근무표의 사람을 알아보지 못한다. 키가 없으면 근무표를 올릴 수 없다
 */
@Component
class WardNames(@Value("\${ward.name-key:}") private val key: String) {

    val available: Boolean = key.isNotBlank()

    init {
        if (!available) LoggerFactory.getLogger(javaClass).warn("ward.name-key 가 없어 병동 근무표를 올릴 수 없다")
    }

    /** 같은 병동의 같은 이름이면 같은 값이 나온다. 병동이 다르면 값도 달라 다른 병동의 사람과 이어 볼 수 없다 */
    fun hash(wardId: Long, name: String): String {
        if (!available) throw ApiException(ErrorCode.FEATURE_NOT_READY)
        val mac = Mac.getInstance(ALGORITHM).apply { init(SecretKeySpec(key.toByteArray(), ALGORITHM)) }
        return HexFormat.of().formatHex(mac.doFinal("$wardId:${name.normalized()}".toByteArray()))
    }

    companion object {
        private const val ALGORITHM = "HmacSHA256"

        /** 강예린 → 강○린, 남궁민수 → 남○민수. 긴 이름은 앞 한 자와 뒤 두 자만 남긴다 */
        fun mask(name: String): String = name.compact().let { it.take(1) + "○" + it.drop(2).takeLast(2) }

        /** 사람이 적거나 근무표에서 읽은 이름을 다듬는다 */
        fun tidy(name: String): String = name.tidied().also {
            require(it.isNotEmpty() && it.length <= WardPerson.NAME_LENGTH) { "이름은 1~${WardPerson.NAME_LENGTH}자여야 합니다" }
        }

        /** 빈칸, 대소문자, 자모를 나눠 적은 것만 다른 이름은 같은 이름이다 */
        fun String.normalized(): String = compact().lowercase()

        private fun String.compact(): String = Normalizer.normalize(this, Normalizer.Form.NFC).filterNot(Char::isWhitespace)
    }
}
