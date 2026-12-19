package duit.server.infrastructure.external.discord.dto

import java.time.LocalDateTime

data class AdminLoginLimitNotice(
    val adminId: String,
    val failures: Long,
    val windowMinutes: Long,
    val lastIp: String,
    val occurredAt: LocalDateTime,
)
