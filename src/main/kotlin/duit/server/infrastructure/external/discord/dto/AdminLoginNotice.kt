package duit.server.infrastructure.external.discord.dto

import java.time.LocalDateTime

data class AdminLoginNotice(
    val method: String,
    val adminId: String,
    val userId: Long,
    val nickname: String,
    val ip: String,
    val userAgent: String?,
    val loggedInAt: LocalDateTime,
)
