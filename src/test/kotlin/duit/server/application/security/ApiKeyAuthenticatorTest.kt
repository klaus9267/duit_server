package duit.server.application.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.security.MessageDigest

@DisplayName("ApiKeyAuthenticator")
class ApiKeyAuthenticatorTest {

    private fun sha256Hex(value: String) =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    @Test
    fun `설정이 비어 있으면 어떤 키도 받지 않는다`() {
        assertNull(ApiKeyAuthenticator("").authenticateOrNull("anything"))
    }

    @Test
    fun `해시가 맞는 키는 그 이름의 운영 도구로 인증한다`() {
        val authenticator = ApiKeyAuthenticator("surfer:${sha256Hex("key-a")}, web:${sha256Hex("key-b").uppercase()}")

        assertEquals(ServiceClient("surfer"), authenticator.authenticateOrNull("key-a")?.principal)
        assertEquals(ServiceClient("web"), authenticator.authenticateOrNull("key-b")?.principal)
        assertNull(authenticator.authenticateOrNull("key-c"))
    }

    @Test
    fun `형식이 틀리면 시작하지 않는다`() {
        assertThrows<IllegalArgumentException> { ApiKeyAuthenticator("surfer") }
        assertThrows<IllegalArgumentException> { ApiKeyAuthenticator("surfer:abc") }
        assertThrows<IllegalArgumentException> { ApiKeyAuthenticator(":${sha256Hex("k")}") }
        assertThrows<IllegalArgumentException> {
            ApiKeyAuthenticator("surfer:${sha256Hex("k1")},surfer:${sha256Hex("k2")}")
        }
    }
}
