package duit.server.infrastructure.external.discord.dto

import java.time.LocalDateTime

data class AdminLoginCodeNotice(
    val adminId: String,
    val code: String,
    val ip: String,
    val userAgent: String?,
    val requestedAt: LocalDateTime,
    val expiresAt: LocalDateTime,
)
