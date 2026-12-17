package duit.server.domain.admin.service

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.repository.AdminRepository
import duit.server.domain.auth.dto.LoginClient
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.discord.dto.AdminLoginNotice
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("AdminLoginAlert")
class AdminLoginAlertTest {

    private val adminRepository = mockk<AdminRepository>()
    private val discordService = mockk<DiscordService>(relaxed = true)
    private val alert = AdminLoginAlert(adminRepository, discordService)

    private val user = User(id = 1L, nickname = "관리자", providerId = "p1")
    private val client = LoginClient("203.0.113.9", "agent/1.0")

    @Test
    fun `관리자 ID 로그인은 접속 정보와 함께 알린다`() {
        val notice = slot<AdminLoginNotice>()
        every { discordService.sendAdminLoginNotification(capture(notice)) } returns Unit

        alert.onAdminLogin(Admin(id = 1L, user = user, adminId = "admin-a", password = "pw"), client)

        assertEquals("admin-a", notice.captured.adminId)
        assertEquals(1L, notice.captured.userId)
        assertEquals("203.0.113.9", notice.captured.ip)
        assertEquals("agent/1.0", notice.captured.userAgent)
        assertEquals("관리자 ID 로그인", notice.captured.method)
    }

    @Test
    fun `관리자인 사용자의 소셜 로그인도 알린다`() {
        every { adminRepository.findAdminIdsByUserId(1L) } returns listOf("admin-a")

        alert.onSocialLogin(user, client)

        verify(exactly = 1) { discordService.sendAdminLoginNotification(match { it.method == "소셜 로그인" && it.adminId == "admin-a" }) }
    }

    @Test
    fun `관리자가 아닌 사용자의 소셜 로그인은 알리지 않는다`() {
        every { adminRepository.findAdminIdsByUserId(1L) } returns emptyList()

        alert.onSocialLogin(user, client)

        verify(exactly = 0) { discordService.sendAdminLoginNotification(any()) }
    }
}
