package duit.server.infrastructure.external.discord

import duit.server.domain.event.entity.Event
import duit.server.infrastructure.external.discord.dto.AdminLoginCodeNotice
import duit.server.infrastructure.external.discord.dto.AdminLoginLimitNotice
import duit.server.infrastructure.external.discord.dto.AdminLoginNotice
import duit.server.infrastructure.external.discord.dto.DiscordEmbed
import duit.server.infrastructure.external.discord.dto.DiscordField
import duit.server.infrastructure.external.discord.dto.DiscordThumbnail
import duit.server.infrastructure.external.discord.dto.DiscordWebhookMessage
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CompletableFuture

@Service
class DiscordService(
    private val restClient: RestClient = RestClient.builder().build()
) {

    private val logger = LoggerFactory.getLogger(DiscordService::class.java)

    @Value("\${discord.webhook.alarm.url:}")
    private val discordAlarmWebhookUrl: String? = null

    @Value("\${discord.webhook.error-monitoring.url:}")
    private val discordErrorWebhookUrl: String? = null

    @Value("\${discord.webhook.admin-login.url:}")
    private val discordAdminLoginWebhookUrl: String? = null

    @Value("\${discord.webhook.admin-login-code.url:}")
    private val discordAdminLoginCodeWebhookUrl: String? = null

    /** [eventTypeName]: 행사 유형 이름 (EventTypeCatalog). 비동기 전송 스레드가 목록을 찾지 않게 호출자가 넘긴다 */
    fun sendNewEventNotification(event: Event, eventTypeName: String) {
        if (discordAlarmWebhookUrl.isNullOrBlank()) {
            throw IllegalStateException("Discord webhook URL이 설정되지 않았습니다")
        }

        CompletableFuture.runAsync {
            try {
                val message = createEventNotificationMessage(event, eventTypeName)

                restClient.post()
                    .uri(discordAlarmWebhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(message)
                    .retrieve()
                    .toBodilessEntity()
            } catch (e: Exception) {
                throw RuntimeException("Discord 알림 전송에 실패했습니다: ${event.title}", e)
            }
        }
    }

    // 제보는 누구나 보낼 수 있다. 제목에 적은 글이 "관리자 화면" 같은 이름의 링크로 보이지 않게, 적은 그대로 보여 준다
    private fun String.asPlainText(): String = replace(MARKDOWN, "\\\\$0").replace(LINE_BREAKS, " ")

    private fun String.asBareUrl(): String = trim().replace(URL_BREAKERS) { URLEncoder.encode(it.value, Charsets.UTF_8).replace("+", "%20") }

    internal fun createEventNotificationMessage(event: Event, eventTypeName: String): DiscordWebhookMessage {
        val description = buildString {
            append("**${event.title.asPlainText()}**\n\n")
            event.startAt
                ?.let { append("• **시작일:** ${it.format(DateTimeFormatter.ofPattern("yyyy년 MM월 dd일"))}\n") }
                ?: append("• **행사 기간:** 없음 (모집만 진행)\n")

            event.endAt?.let {
                append("• **종료일:** ${it.format(DateTimeFormatter.ofPattern("yyyy년 MM월 dd일"))}\n")
            }

            append("• **주최기관:** ${event.hosts.joinToString { it.name.asPlainText() }}\n")
            append("• **행사 유형:** $eventTypeName\n")

            // 모집 마감만 있는 행사(행사 기간 없는 공모전 등)도 마감일이 보이도록 한쪽만 있어도 적는다
            listOf(event.recruitmentStartAt, event.recruitmentEndAt)
                .takeIf { dates -> dates.any { it != null } }
                ?.joinToString(" ~ ") { it?.format(DateTimeFormatter.ofPattern("MM/dd HH:mm")).orEmpty() }
                ?.let { append("• **모집 기간:** ${it.trim()}\n") }

            append("• **행사 URL:** ${event.uri.asBareUrl()}")
        }

        val embed = DiscordEmbed(
            title = "🎉 새로운 간호 행사가 등록되었습니다!",
            description = description,
            color = 0x00ff00,
            thumbnail = event.thumbnail?.let { DiscordThumbnail(it) },
            timestamp = java.time.Instant.now().toString()
        )

        return DiscordWebhookMessage(
            username = "Duty Bot",
            embeds = listOf(embed)
        )
    }

    /**
     * 500번대 서버 에러를 Discord로 알림
     *
     * @param errorCode 에러 코드 (예: INTERNAL_SERVER_ERROR)
     * @param message 에러 메시지
     * @param path 요청 경로
     * @param traceId 추적 ID
     * @param timestamp 발생 시각
     * @param exception 예외 객체 (스택트레이스 포함)
     */
    fun sendServerErrorNotification(
        errorCode: String,
        message: String,
        path: String,
        timestamp: LocalDateTime,
        exception: Exception
    ) {
        // errorWebhookUrl이 null이면 조용히 리턴
        if (discordErrorWebhookUrl.isNullOrBlank()) {
            logger.warn("Discord error webhook URL is not configured. Skipping error notification.")
            return
        }

        CompletableFuture.runAsync {
            try {
                val stackTrace = exception.stackTraceToString()
                    .take(1000)  // Discord 메시지 길이 제한 고려
                    .let { if (it.length >= 1000) "$it..." else it }

                val discordMessage = DiscordWebhookMessage(
                    username = "DU-IT Error Monitor",
                    embeds = listOf(
                        DiscordEmbed(
                            title = "🚨 서버 에러 발생",
                            description = """
                                **에러 코드**: `$errorCode`
                                **메시지**: $message
                                **경로**: `$path`
                                **발생 시각**: ${timestamp.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)}
                            """.trimIndent(),
                            color = 0xFF0000,  // 빨강
                            fields = listOf(
                                DiscordField(
                                    name = "Stack Trace",
                                    value = "```\n$stackTrace\n```",
                                    inline = false
                                )
                            ),
                            timestamp = timestamp.atZone(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                        )
                    )
                )

                restClient.post()
                    .uri(discordErrorWebhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(discordMessage)
                    .retrieve()
                    .toBodilessEntity()

                logger.info("Server error notification sent to Discord")
            } catch (e: Exception) {
                logger.error("Failed to send error notification to Discord", e)
            }
        }
    }

    /**
     * AI 비서 운영 알림 (공급자 예산 초과·잔액 부족·인증 실패 등). 오류 모니터링 웹훅으로 보낸다.
     * 사용자 정보나 대화 내용은 넣지 않는다.
     */
    fun sendAssistantAlert(title: String, detail: String) = sendToMonitoring(
        username = "DU-IT AI 비서",
        title = "🤖 $title",
        description = detail.take(1500),
        color = 0xFF8C00,
    )

    /** 신고가 들어왔다. 채널에는 번호만 남기고 내용은 관리자 API 로 본다 */
    fun sendUserReportNotice(reportId: Long) = sendToMonitoring(
        username = "DU-IT 신고",
        title = "🚩 신고 #$reportId",
        description = "24시간 안에 확인해 주세요. `GET /api/v1/admin/user-reports?status=RECEIVED`",
        color = 0xE74C3C,
    )

    /** 운영자가 보는 채널로 보낸다. 웹훅이 없으면 건너뛴다. 부른 쪽을 기다리게 하지 않도록 비동기로 보낸다 */
    private fun sendToMonitoring(username: String, title: String, description: String, color: Int) {
        if (discordErrorWebhookUrl.isNullOrBlank()) {
            logger.warn("Discord error webhook URL is not configured. Skipping alert: {}", title)
            return
        }
        CompletableFuture.runAsync {
            try {
                val now = LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                restClient.post()
                    .uri(discordErrorWebhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(
                        DiscordWebhookMessage(
                            username = username,
                            embeds = listOf(
                                DiscordEmbed(
                                    title = title,
                                    description = description,
                                    color = color,
                                    timestamp = now.atZone(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                                )
                            )
                        )
                    )
                    .retrieve()
                    .toBodilessEntity()
            } catch (e: Exception) {
                logger.error("Failed to send alert to Discord: {}", title, e)
            }
        }
    }

    /** 관리자 로그인 알림. 웹훅이 없으면 건너뛴다. 로그인 응답을 기다리게 하지 않도록 비동기로 보낸다 */
    fun sendAdminLoginNotification(notice: AdminLoginNotice) {
        if (discordAdminLoginWebhookUrl.isNullOrBlank()) {
            logger.warn("Discord admin-login webhook URL is not configured. Skipping admin login notification.")
            return
        }

        CompletableFuture.runAsync {
            try {
                restClient.post()
                    .uri(discordAdminLoginWebhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(createAdminLoginMessage(notice))
                    .retrieve()
                    .toBodilessEntity()
            } catch (e: Exception) {
                logger.error("Failed to send admin login notification to Discord", e)
            }
        }
    }

    /** 관리자 비밀번호 실패가 한도에 닿았다는 알림. 관리자 로그인 알림과 같은 채널로 보낸다 */
    fun sendAdminLoginLimitNotification(notice: AdminLoginLimitNotice) {
        if (discordAdminLoginWebhookUrl.isNullOrBlank()) {
            logger.warn("Discord admin-login webhook URL is not configured. Skipping admin login limit notification.")
            return
        }

        CompletableFuture.runAsync {
            try {
                restClient.post()
                    .uri(discordAdminLoginWebhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(createAdminLoginLimitMessage(notice))
                    .retrieve()
                    .toBodilessEntity()
            } catch (e: Exception) {
                logger.error("Failed to send admin login limit notification to Discord", e)
            }
        }
    }

    fun isAdminLoginCodeConfigured(): Boolean = !discordAdminLoginCodeWebhookUrl.isNullOrBlank()

    /** 관리자 로그인 인증 코드. 관리자만 볼 수 있는 채널의 웹훅이어야 한다. 로그인 응답을 기다리게 하지 않도록 비동기로 보낸다 */
    fun sendAdminLoginCode(notice: AdminLoginCodeNotice) {
        val webhookUrl = discordAdminLoginCodeWebhookUrl?.takeIf { it.isNotBlank() }
            ?: return logger.error("Discord admin-login-code webhook URL is not configured. Login code was not sent.")

        CompletableFuture.runAsync {
            try {
                restClient.post()
                    .uri(webhookUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(createAdminLoginCodeMessage(notice))
                    .retrieve()
                    .toBodilessEntity()
            } catch (e: Exception) {
                logger.error("Failed to send admin login code to Discord", e)
            }
        }
    }

    // 코드는 알림 미리보기에서도 보이도록 content 에 둔다
    private fun createAdminLoginCodeMessage(notice: AdminLoginCodeNotice): DiscordWebhookMessage =
        DiscordWebhookMessage(
            content = "🔑 관리자 로그인 인증 코드 `${notice.code}`",
            username = "DU-IT Admin Login",
            embeds = listOf(
                DiscordEmbed(
                    title = "🔑 관리자 로그인 인증 코드",
                    description = """
                        ## ${notice.code}
                        ${notice.expiresAt.format(DateTimeFormatter.ofPattern("HH:mm:ss"))}까지 로그인 화면에 입력하세요.
                        본인이 요청하지 않았다면 비밀번호가 유출된 것입니다. 코드를 입력하지 말고 비밀번호를 바꾸세요.
                    """.trimIndent(),
                    color = 0x3B82F6,
                    fields = listOf(
                        DiscordField(name = "관리자 ID", value = "`${notice.adminId}`", inline = true),
                        DiscordField(name = "IP", value = "`${notice.ip}`", inline = true),
                        DiscordField(name = "요청 시각", value = notice.requestedAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")), inline = true),
                        DiscordField(name = "User-Agent", value = "```\n${sanitizeUserAgent(notice.userAgent)}\n```", inline = false),
                    ),
                    timestamp = notice.requestedAt.atZone(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                )
            )
        )

    private fun createAdminLoginLimitMessage(notice: AdminLoginLimitNotice): DiscordWebhookMessage =
        DiscordWebhookMessage(
            username = "DU-IT Admin Login",
            embeds = listOf(
                DiscordEmbed(
                    title = "⛔ 관리자 비밀번호 실패 한도",
                    description = """
                        최근 ${notice.windowMinutes}분 동안 비밀번호가 ${notice.failures}번 틀렸습니다.
                        이 수가 줄어들 때까지 인증을 마친 기기가 아닌 곳에서는 비밀번호가 맞아도 "아이디 또는 비밀번호가 일치하지 않습니다"로 거절합니다.
                        인증을 마친 기기에서는 그대로 로그인할 수 있습니다. 본인이 틀린 것이 아니라면 비밀번호를 바꾸세요.
                    """.trimIndent(),
                    color = 0xEF4444,
                    fields = listOf(
                        DiscordField(name = "관리자 ID", value = "`${notice.adminId}`", inline = true),
                        DiscordField(name = "마지막 IP", value = "`${notice.lastIp}`", inline = true),
                        DiscordField(name = "시각", value = notice.occurredAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")), inline = true),
                    ),
                    timestamp = notice.occurredAt.atZone(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                )
            )
        )

    // User-Agent 는 요청자가 정하는 값이라 길이를 자르고 코드 블록 안에 넣는다
    private fun sanitizeUserAgent(userAgent: String?): String =
        userAgent?.replace("`", "'")?.take(200)?.takeIf { it.isNotBlank() } ?: "(없음)"

    private fun createAdminLoginMessage(notice: AdminLoginNotice): DiscordWebhookMessage {
        val userAgent = sanitizeUserAgent(notice.userAgent)
        return DiscordWebhookMessage(
            username = "DU-IT Admin Login",
            embeds = listOf(
                DiscordEmbed(
                    title = "🔐 듀잇 관리자 로그인",
                    color = 0xF5A623,
                    fields = listOf(
                        DiscordField(name = "관리자 ID", value = "`${notice.adminId}`", inline = true),
                        DiscordField(name = "사용자", value = "${notice.userId} (${notice.nickname.replace("`", "'").take(50)})", inline = true),
                        DiscordField(name = "방식", value = notice.method, inline = true),
                        DiscordField(name = "IP", value = "`${notice.ip}`", inline = true),
                        DiscordField(name = "시각", value = notice.loggedInAt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")), inline = true),
                        DiscordField(name = "User-Agent", value = "```\n$userAgent\n```", inline = false),
                    ),
                    timestamp = notice.loggedInAt.atZone(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                )
            )
        )
    }

    companion object {
        private val MARKDOWN = Regex("""[\\\[\]()<>*_~`|#]""")
        private val LINE_BREAKS = Regex("""\s*[\r\n]+\s*""")
        private val URL_BREAKERS = Regex("""[\s\[\]<>`]""")
    }
}
