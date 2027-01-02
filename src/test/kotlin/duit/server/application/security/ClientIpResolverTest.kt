package duit.server.application.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockHttpServletRequest

@DisplayName("ClientIpResolver")
class ClientIpResolverTest {

    private val resolver = ClientIpResolver()

    private fun request(peer: String, forwardedFor: String? = null) =
        MockHttpServletRequest().apply {
            remoteAddr = peer
            forwardedFor?.let { addHeader("X-Forwarded-For", it) }
        }

    @Test
    fun `외부에서 바로 들어오면 X-Forwarded-For 를 보지 않는다`() {
        assertEquals("198.51.100.7", resolver.resolve(request("198.51.100.7", "8.8.8.8")))
    }

    @Test
    fun `프록시를 거치면 프록시가 넘긴 주소를 쓴다`() {
        assertEquals("203.0.113.5", resolver.resolve(request("172.18.0.1", "203.0.113.5")))
    }

    @Test
    fun `여러 값이면 오른쪽에서 처음 나오는 외부 주소를 쓴다`() {
        assertEquals("203.0.113.5", resolver.resolve(request("172.18.0.1", "8.8.8.8, 203.0.113.5")))
        assertEquals("203.0.113.5", resolver.resolve(request("127.0.0.1", "8.8.8.8, 203.0.113.5, 127.0.0.1")))
    }

    @Test
    fun `IPv6 주소도 다룬다`() {
        assertEquals("2001:db8::1", resolver.resolve(request("::1", "2001:db8::1")))
        assertEquals("2001:db8::1", resolver.resolve(request("172.18.0.1", "2001:db8::1, fd00::2")))
    }

    @Test
    fun `헤더가 없거나 IP 가 아니면 접속 주소를 쓴다`() {
        assertEquals("172.18.0.1", resolver.resolve(request("172.18.0.1")))
        assertEquals("172.18.0.1", resolver.resolve(request("172.18.0.1", "evil.example.com")))
        assertEquals("172.18.0.1", resolver.resolve(request("172.18.0.1", "999.1.1.1")))
        assertEquals("172.18.0.1", resolver.resolve(request("172.18.0.1", "10.0.0.5, 192.168.0.9")))
    }

    @Test
    fun `내부망에서 프록시 없이 온 요청만 안에서 온 것으로 본다`() {
        assertTrue(resolver.isFromInside(request("172.18.0.5")))
        assertTrue(resolver.isFromInside(request("127.0.0.1")))

        assertFalse(resolver.isFromInside(request("203.0.113.5")))
        listOf("203.0.113.5", "127.0.0.1", "unknown").forEach { assertFalse(resolver.isFromInside(request("172.18.0.1", it))) }
        assertFalse(resolver.isFromInside(request("172.18.0.1").apply { addHeader("X-Real-IP", "203.0.113.5") }))
    }
}
