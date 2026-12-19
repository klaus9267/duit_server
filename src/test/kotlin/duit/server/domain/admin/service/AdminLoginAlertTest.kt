package duit.server.domain.admin.service

import duit.server.domain.admin.entity.Admin
import duit.server.domain.auth.dto.LoginClient
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.discord.dto.AdminLoginNotice
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("AdminLoginAlert")
class AdminLoginAlertTest {

    private val discordService = mockk<DiscordService>(relaxed = true)
    private val alert = AdminLoginAlert(discordService)

    private val user = User(id = 1L, nickname = "관리자", providerId = "p1")
    private val client = LoginClient("203.0.113.9", "agent/1.0")

    @Test
    fun `관리자 토큰을 발급하면 접속 정보와 로그인 방식을 함께 알린다`() {
        val notice = slot<AdminLoginNotice>()
        every { discordService.sendAdminLoginNotification(capture(notice)) } returns Unit

        alert.onAdminLogin(Admin(id = 1L, user = user, adminId = "admin-a", password = "pw"), client, AdminLoginMethod.LOGIN_CODE)

        assertEquals("admin-a", notice.captured.adminId)
        assertEquals(1L, notice.captured.userId)
        assertEquals("203.0.113.9", notice.captured.ip)
        assertEquals("agent/1.0", notice.captured.userAgent)
        assertEquals(AdminLoginMethod.LOGIN_CODE.label, notice.captured.method)
    }
}
