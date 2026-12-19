package duit.server.application.security

import duit.server.domain.admin.repository.AdminRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder

@DisplayName("AdminAccess.isGranted")
class AdminAccessTest {

    private val adminRepository = mockk<AdminRepository>()
    private val adminAccess = AdminAccess(adminRepository)

    @AfterEach
    fun tearDown() {
        SecurityContextHolder.clearContext()
    }

    private fun authenticate(principal: Any, vararg roles: String) {
        SecurityContextHolder.getContext().authentication =
            UsernamePasswordAuthenticationToken(principal, null, roles.map(::SimpleGrantedAuthority))
    }

    @Test
    fun `관리자 토큰을 가진 관리자면 true`() {
        authenticate(42L, "ROLE_USER", JwtTokenProvider.ROLE_ADMIN)
        every { adminRepository.existsByUserId(42L) } returns true

        assertTrue(adminAccess.isGranted())
    }

    @Test
    fun `관리자인 사용자여도 사용자 토큰이면 관리자 조회 없이 false`() {
        authenticate(42L, "ROLE_USER")

        assertFalse(adminAccess.isGranted())
        verify(exactly = 0) { adminRepository.existsByUserId(any()) }
    }

    @Test
    fun `관리자 토큰이어도 관리자가 아니면 false`() {
        authenticate(42L, "ROLE_USER", JwtTokenProvider.ROLE_ADMIN)
        every { adminRepository.existsByUserId(42L) } returns false

        assertFalse(adminAccess.isGranted())
    }

    @Test
    fun `API 키면 true`() {
        authenticate(ServiceClient("surfer"), "ROLE_SERVICE")

        assertTrue(adminAccess.isGranted())
    }

    @Test
    fun `인증 정보가 없으면 false`() {
        assertFalse(adminAccess.isGranted())
    }
}
