package duit.server.infrastructure.external.firebase

import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.ApnsConfig
import com.google.firebase.messaging.Aps
import com.google.firebase.messaging.ApsAlert
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.Notification
import duit.server.domain.user.service.UserDeviceTokenService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant

@Service
class FCMService(
    private val firebaseMessaging: FirebaseMessaging,
    private val userDeviceTokenService: UserDeviceTokenService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** @param timeSensitiveFor 이 시간 안에 알아야 뜻이 있는 알림이다. 방해 금지 중에도 띄우고, 그동안 닿지 못했으면 버린다 */
    fun sendAlarms(
        deviceTokens: List<String>,
        title: String,
        body: String,
        data: Map<String, String> = emptyMap(),
        timeSensitiveFor: Duration? = null,
    ) = send(deviceTokens, type = data["type"].orEmpty()) { token -> buildMessage(token, title, body, data, timeSensitiveFor) }

    /**
     * 서버에 없는 값(수험번호, 전화할 번호)을 폰이 더해서 띄우는 알림.
     * iOS 는 알림 확장이 글을 고친다. 고치지 못해도 보낸 글이 뜬다. 안드로이드는 data 의 title·body 로 앱이 직접 띄우므로
     * 기기별로 로그인하는 앱에만 보낸다
     */
    fun sendAlarmsToComplete(
        deviceTokens: List<String>,
        title: String,
        body: String,
        data: Map<String, String> = emptyMap(),
        timeSensitiveFor: Duration? = null,
    ) = send(deviceTokens, type = data["type"].orEmpty()) { token -> buildMessageToComplete(token, title, body, data, timeSensitiveFor) }

    /** 화면에 띄우지 않고 앱만 깨운다. 꺼져 있던 폰에는 종류마다 마지막 하나만 간다 */
    fun sendSilently(deviceTokens: List<String>, type: SilentPushType) =
        send(deviceTokens, type = type.value) { token -> buildSilentMessage(token, type) }

    /** @param type 알림의 종류. 실패를 로그에 남길 때만 쓴다 */
    private fun send(deviceTokens: List<String>, type: String, message: (String) -> Message) {
        val invalidTokens = deviceTokens.distinct()
            .chunked(MAX_MESSAGES_PER_REQUEST)
            .flatMap { tokens -> sendChunk(tokens, type, message) }

        deleteInvalidTokens(invalidTokens)
    }

    /** 다시 보낼 수 없는 토큰을 돌려준다 */
    private fun sendChunk(tokens: List<String>, type: String, message: (String) -> Message): List<String> {
        val response = try {
            firebaseMessaging.sendEach(tokens.map(message))
        } catch (e: Exception) {
            // 제목에는 사용자가 쓴 글이 들어갈 수 있어 종류만 남긴다
            log.error("FCM 발송 중 예외 발생 - tokens: {}개, type: {}", tokens.size, type, e)
            return emptyList()
        }
        if (response.failureCount == 0) return emptyList()

        val invalidTokens = response.responses.withIndex()
            .filterNot { (_, result) -> result.isSuccessful }
            .mapNotNull { (index, result) ->
                val errorCode = result.exception?.messagingErrorCode
                log.warn("FCM 발송 실패 - {}/{}번째, code: {}, error: {}", index + 1, tokens.size, errorCode, result.exception?.message)
                tokens[index].takeIf { errorCode in INVALID_TOKEN_ERRORS }
            }
        log.warn(
            "FCM 발송 결과 - 총: {}, 성공: {}, 실패: {}",
            response.responses.size,
            response.successCount,
            response.failureCount
        )
        return invalidTokens
    }

    private fun deleteInvalidTokens(tokens: List<String>) {
        if (tokens.isEmpty()) return
        try {
            val deleted = userDeviceTokenService.deleteTokens(tokens)
            log.info("FCM 무효 토큰 삭제 - 대상: {}개, 삭제: {}개", tokens.size, deleted)
        } catch (e: Exception) {
            log.warn("FCM 무효 토큰 삭제 실패 - 대상: {}개", tokens.size, e)
        }
    }

    private fun buildMessage(token: String, title: String, body: String, data: Map<String, String>, timeSensitiveFor: Duration?): Message =
        Message.builder()
            .setToken(token)
            .setNotification(Notification.builder().setTitle(title).setBody(body).build())
            .putAllData(data)
            .setApnsConfig(alertApnsConfig(timeSensitiveFor))
            .setAndroidConfig(alertAndroidConfig(timeSensitiveFor))
            .build()

    /** 바깥에 notification 을 두면 안드로이드가 앱을 거치지 않고 띄운다. 띄울 글을 iOS 에는 apns 안에, 안드로이드에는 data 에 싣는다 */
    private fun buildMessageToComplete(token: String, title: String, body: String, data: Map<String, String>, timeSensitiveFor: Duration?): Message =
        Message.builder()
            .setToken(token)
            .putAllData(data + mapOf("title" to title, "body" to body))
            .setApnsConfig(
                alertApnsConfig(timeSensitiveFor) {
                    setAlert(ApsAlert.builder().setTitle(title).setBody(body).build())
                    setMutableContent(true)
                }
            )
            .setAndroidConfig(alertAndroidConfig(timeSensitiveFor))
            .build()

    /** iOS 는 앱에 '시간에 민감한 알림' 권한이 있어야 방해 금지 중에도 띄운다. 없으면 보통 알림으로 뜬다 */
    private fun alertApnsConfig(timeSensitiveFor: Duration?, content: Aps.Builder.() -> Unit = {}): ApnsConfig {
        val aps = Aps.builder().setContentAvailable(true).setSound("default").apply(content)
        val config = ApnsConfig.builder()
            .putHeader("apns-push-type", "alert")
            .putHeader("apns-priority", "10")
        if (timeSensitiveFor != null) {
            aps.putCustomData("interruption-level", "time-sensitive")
            config.putHeader("apns-expiration", (Instant.now() + timeSensitiveFor).epochSecond.toString())
        }
        return config.setAps(aps.build()).build()
    }

    private fun alertAndroidConfig(timeSensitiveFor: Duration?): AndroidConfig =
        AndroidConfig.builder()
            .setPriority(AndroidConfig.Priority.HIGH)
            .apply { timeSensitiveFor?.let { setTtl(it.toMillis()) } }
            .build()

    private fun buildSilentMessage(token: String, type: SilentPushType): Message =
        Message.builder()
            .setToken(token)
            .putData("type", type.value)
            .setApnsConfig(
                ApnsConfig.builder()
                    .putHeader("apns-push-type", "background")
                    .putHeader("apns-priority", "5")
                    .putHeader("apns-collapse-id", type.value)
                    .setAps(Aps.builder().setContentAvailable(true).build())
                    .build()
            )
            .setAndroidConfig(
                AndroidConfig.builder()
                    .setPriority(AndroidConfig.Priority.NORMAL)
                    .setCollapseKey(type.value)
                    .build()
            )
            .build()

    companion object {
        // FirebaseMessaging.sendEach 가 한 번에 받는 최대 메시지 수
        const val MAX_MESSAGES_PER_REQUEST = 500

        // 앱 삭제 등으로 다시 쓸 수 없는 토큰. 일시 오류(UNAVAILABLE, INTERNAL 등)는 지우지 않는다
        private val INVALID_TOKEN_ERRORS = setOf(MessagingErrorCode.UNREGISTERED, MessagingErrorCode.SENDER_ID_MISMATCH)
    }
}
