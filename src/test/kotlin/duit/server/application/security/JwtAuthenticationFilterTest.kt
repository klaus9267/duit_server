package duit.server.application.security

import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.mock.web.MockFilterChain
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import java.security.MessageDigest
import java.time.LocalDateTime

@DisplayName("JwtAuthenticationFilter")
class JwtAuthenticationFilterTest {

    private val jwtTokenProvider = mockk<JwtTokenProvider>()
    private val apiKeyAuthenticator = ApiKeyAuthenticator("surfer:${sha256Hex("service-key")}")
    private val signedOutDevices = SignedOutDevices()
    private val filter = JwtAuthenticationFilter(jwtTokenProvider, apiKeyAuthenticator, signedOutDevices)

    @AfterEach
    fun clearContext() = SecurityContextHolder.clearContext()

    @Test
    fun `토큰은 요청마다 한 번만 파싱한다`() {
        every { jwtTokenProvider.getAuthenticationOrNull("token") } returns
            UsernamePasswordAuthenticationToken(7L, null, emptyList())

        filter.doFilter(requestWith("Bearer token"), MockHttpServletResponse(), MockFilterChain())

        verify(exactly = 1) { jwtTokenProvider.getAuthenticationOrNull("token") }
        confirmVerified(jwtTokenProvider)
        assertEquals(7L, SecurityContextHolder.getContext().authentication?.principal)
    }

    @Test
    fun `유효하지 않은 토큰이면 인증 정보를 비워 둔다`() {
        every { jwtTokenProvider.getAuthenticationOrNull("bad") } returns null

        filter.doFilter(requestWith("Bearer bad"), MockHttpServletResponse(), MockFilterChain())

        assertNull(SecurityContextHolder.getContext().authentication)
    }

    @Test
    fun `Bearer 헤더가 없으면 토큰을 보지 않는다`() {
        filter.doFilter(MockHttpServletRequest("GET", "/api/v2/events"), MockHttpServletResponse(), MockFilterChain())

        confirmVerified(jwtTokenProvider)
        assertNull(SecurityContextHolder.getContext().authentication)
    }

    @Test
    fun `JWT 가 아니고 등록된 API 키면 운영 도구로 인증한다`() {
        every { jwtTokenProvider.getAuthenticationOrNull("service-key") } returns null

        filter.doFilter(requestWith("Bearer service-key"), MockHttpServletResponse(), MockFilterChain())

        assertEquals(ServiceClient("surfer"), SecurityContextHolder.getContext().authentication?.principal)
    }

    @Test
    fun `등록되지 않은 API 키면 인증 정보를 비워 둔다`() {
        every { jwtTokenProvider.getAuthenticationOrNull("other-key") } returns null

        filter.doFilter(requestWith("Bearer other-key"), MockHttpServletResponse(), MockFilterChain())

        assertNull(SecurityContextHolder.getContext().authentication)
    }

    @Test
    fun `로그아웃한 기기의 토큰이면 인증하지 않고 로그아웃한 기기라고 표시한다`() {
        stubDeviceToken("before", DeviceSession(deviceId = 3L, sessionNo = 1))
        stubDeviceToken("after", DeviceSession(deviceId = 3L, sessionNo = 2))
        signedOutDevices.add(deviceId = 3L, sessionNo = 2, signedOutAt = LocalDateTime.now())

        val before = requestWith("Bearer before").also { filter.doFilter(it, MockHttpServletResponse(), MockFilterChain()) }
        assertNull(SecurityContextHolder.getContext().authentication)
        assertEquals(true, before.getAttribute(JwtAuthenticationFilter.DEVICE_SIGNED_OUT_ATTRIBUTE))

        // 그 뒤 새로 로그인해 받은 토큰은 받는다
        val after = requestWith("Bearer after").also { filter.doFilter(it, MockHttpServletResponse(), MockFilterChain()) }
        assertEquals(7L, SecurityContextHolder.getContext().authentication?.principal)
        assertNull(after.getAttribute(JwtAuthenticationFilter.DEVICE_SIGNED_OUT_ATTRIBUTE))
    }

    private fun stubDeviceToken(token: String, session: DeviceSession) {
        every { jwtTokenProvider.getAuthenticationOrNull(token) } returns
            UsernamePasswordAuthenticationToken(7L, null, emptyList()).apply { details = session }
    }

    private fun sha256Hex(value: String) =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun requestWith(authorization: String) =
        MockHttpServletRequest("GET", "/api/v2/events").apply { addHeader("Authorization", authorization) }
}
