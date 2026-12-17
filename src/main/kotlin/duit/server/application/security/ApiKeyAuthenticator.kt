package duit.server.application.security

import org.springframework.beans.factory.annotation.Value
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** API 키로 들어온 운영 도구(서퍼 등). 사용자가 아니므로 사용자 ID 가 필요한 API 는 쓸 수 없다 */
data class ServiceClient(val name: String)

/**
 * `Authorization: Bearer <API 키>` 인증.
 *
 * 설정(api-keys)에는 키 원문이 아니라 `이름:SHA-256(키) hex` 를 쉼표로 이어 둔다. 비어 있으면 API 키 인증을 쓰지 않는다.
 * 키 발급: `openssl rand -hex 32` 로 만든 값을 운영 도구에 주고, `printf %s <키> | sha256sum` 결과를 서버 설정에 넣는다.
 */
@Component
class ApiKeyAuthenticator(
    @Value("\${api-keys:}") config: String,
) {
    private val clients: List<Pair<ServiceClient, ByteArray>> = config.split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { entry ->
            val name = entry.substringBefore(':', "").trim()
            val hash = entry.substringAfter(':', "").trim().lowercase()
            require(name.isNotEmpty() && HEX_SHA256.matches(hash)) { "api-keys 형식은 이름:SHA-256 hex 입니다" }
            ServiceClient(name) to hash.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }
        .also { entries -> require(entries.map { it.first }.distinct().size == entries.size) { "api-keys 이름이 중복됩니다" } }

    fun authenticateOrNull(token: String): Authentication? {
        if (clients.isEmpty()) return null
        val digest = sha256(token)
        return clients.firstOrNull { (_, hash) -> MessageDigest.isEqual(hash, digest) }
            ?.let { (client, _) -> UsernamePasswordAuthenticationToken(client, null, listOf(SimpleGrantedAuthority(ROLE))) }
    }

    private fun sha256(value: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(StandardCharsets.UTF_8))

    companion object {
        private const val ROLE = "ROLE_SERVICE"
        private val HEX_SHA256 = Regex("[0-9a-f]{64}")
    }
}
