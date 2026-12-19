package duit.server.domain.admin.service

import duit.server.domain.admin.entity.Admin
import duit.server.domain.auth.dto.LoginClient
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.discord.dto.AdminLoginLimitNotice
import duit.server.infrastructure.external.discord.dto.AdminLoginNotice
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

/** 관리자 토큰을 발급할 때와 비밀번호 실패가 한도에 닿았을 때 Discord 로 알린다 (관리자 권한은 관리자 로그인으로만 얻는다) */
@Component
class AdminLoginAlert(
    private val discordService: DiscordService,
) {
    fun onAdminLogin(admin: Admin, client: LoginClient, method: AdminLoginMethod) =
        discordService.sendAdminLoginNotification(
            AdminLoginNotice(
                method = method.label,
                adminId = admin.adminId,
                userId = admin.user.id!!,
                nickname = admin.user.nickname,
                ip = client.ip,
                userAgent = client.userAgent,
                loggedInAt = LocalDateTime.now(),
            )
        )

    fun onPasswordFailureLimit(admin: Admin, lastIp: String, failures: Long, window: Duration, at: LocalDateTime) =
        discordService.sendAdminLoginLimitNotification(
            AdminLoginLimitNotice(
                adminId = admin.adminId,
                failures = failures,
                windowMinutes = window.toMinutes(),
                lastIp = lastIp,
                occurredAt = at,
            )
        )
}

enum class AdminLoginMethod(val label: String) {
    PASSWORD("관리자 ID 로그인"),
    TRUSTED_DEVICE("관리자 ID 로그인 · 신뢰 기기"),
    LOGIN_CODE("관리자 ID 로그인 · 인증 코드 확인"),
}
