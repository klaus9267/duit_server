package duit.server.domain.admin.service

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.repository.AdminRepository
import duit.server.domain.auth.dto.LoginClient
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.discord.dto.AdminLoginNotice
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/** 관리자 권한이 있는 토큰이 발급될 때 Discord 로 알린다 (관리자 ID 로그인, 관리자 사용자의 소셜 로그인) */
@Component
class AdminLoginAlert(
    private val adminRepository: AdminRepository,
    private val discordService: DiscordService,
) {
    fun onAdminLogin(admin: Admin, client: LoginClient) =
        send(method = "관리자 ID 로그인", adminId = admin.adminId, user = admin.user, client = client)

    fun onSocialLogin(user: User, client: LoginClient) {
        adminRepository.findAdminIdsByUserId(user.id!!).firstOrNull()
            ?.let { send(method = "소셜 로그인", adminId = it, user = user, client = client) }
    }

    private fun send(method: String, adminId: String, user: User, client: LoginClient) =
        discordService.sendAdminLoginNotification(
            AdminLoginNotice(
                method = method,
                adminId = adminId,
                userId = user.id!!,
                nickname = user.nickname,
                ip = client.ip,
                userAgent = client.userAgent,
                loggedInAt = LocalDateTime.now(),
            )
        )
}
