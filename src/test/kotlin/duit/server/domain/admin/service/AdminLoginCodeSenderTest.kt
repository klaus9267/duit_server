package duit.server.domain.admin.service

import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.discord.dto.AdminLoginCodeNotice
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.LocalDateTime

@DisplayName("AdminLoginCodeSender")
class AdminLoginCodeSenderTest {

    private val discordService = mockk<DiscordService>(relaxed = true)
    private val sender = AdminLoginCodeSender(discordService)

    private val notice = LocalDateTime.of(2026, 12, 19, 10, 0).let {
        AdminLoginCodeNotice(
            adminId = "admin-a",
            code = "123456",
            ip = "203.0.113.9",
            userAgent = "agent/1.0",
            requestedAt = it,
            expiresAt = it.plusMinutes(5),
        )
    }

    @AfterEach
    fun tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization()
    }

    @Test
    fun `트랜잭션 안에서는 커밋된 뒤에 보낸다`() {
        TransactionSynchronizationManager.initSynchronization()

        sender.sendAfterCommit(notice)

        verify(exactly = 0) { discordService.sendAdminLoginCode(any()) }
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit)
        verify(exactly = 1) { discordService.sendAdminLoginCode(notice) }
    }

    @Test
    fun `롤백되면 보내지 않는다`() {
        TransactionSynchronizationManager.initSynchronization()

        sender.sendAfterCommit(notice)
        TransactionSynchronizationManager.getSynchronizations()
            .forEach { it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK) }

        verify(exactly = 0) { discordService.sendAdminLoginCode(any()) }
    }

    @Test
    fun `트랜잭션 밖에서는 바로 보낸다`() {
        sender.sendAfterCommit(notice)

        verify(exactly = 1) { discordService.sendAdminLoginCode(notice) }
    }

    @Test
    fun `웹훅이 없으면 설정되지 않은 것으로 본다`() {
        every { discordService.isAdminLoginCodeConfigured() } returns false

        assertFalse(sender.isConfigured())
    }
}
