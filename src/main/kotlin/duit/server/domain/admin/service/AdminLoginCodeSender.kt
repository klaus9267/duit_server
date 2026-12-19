package duit.server.domain.admin.service

import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.discord.dto.AdminLoginCodeNotice
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * 관리자 로그인 인증 코드를 트랜잭션 커밋 뒤에 Discord 로 보낸다 (performance D-023 과 같은 방식).
 *  - 인증 요청이 저장되기 전에 코드가 도착하지 않고, 롤백되면 보내지 않는다.
 *  - 전송은 DiscordService 가 비동기로 하므로 로그인 응답이 Discord 왕복을 기다리지 않는다.
 */
@Component
class AdminLoginCodeSender(
    private val discordService: DiscordService,
) {
    fun isConfigured(): Boolean = discordService.isAdminLoginCodeConfigured()

    fun sendAfterCommit(notice: AdminLoginCodeNotice) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            discordService.sendAdminLoginCode(notice)
            return
        }
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun afterCommit() = discordService.sendAdminLoginCode(notice)
        })
    }
}
