package duit.server.infrastructure.external.firebase

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.api.client.json.gson.GsonFactory
import com.google.firebase.messaging.BatchResponse
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.SendResponse
import duit.server.domain.user.service.UserDeviceTokenService
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import java.time.Duration
import java.time.Instant

@DisplayName("FCMService 단위 테스트")
class FCMServiceTest {

    private lateinit var firebaseMessaging: FirebaseMessaging
    private lateinit var userDeviceTokenService: UserDeviceTokenService
    private lateinit var fcmService: FCMService

    @BeforeEach
    fun setUp() {
        firebaseMessaging = mockk()
        userDeviceTokenService = mockk()
        every { userDeviceTokenService.deleteTokens(any()) } answers { firstArg<Collection<String>>().size }
        fcmService = FCMService(firebaseMessaging, userDeviceTokenService)
    }

    @Test
    @DisplayName("다시 쓸 수 없는 토큰(UNREGISTERED, SENDER_ID_MISMATCH)만 지우고 일시 오류 토큰은 남긴다")
    fun deletesOnlyInvalidTokens() {
        every { firebaseMessaging.sendEach(any<List<Message>>()) } returns batchResponse(
            success(),
            failure(MessagingErrorCode.UNREGISTERED),
            failure(MessagingErrorCode.UNAVAILABLE),
            failure(MessagingErrorCode.SENDER_ID_MISMATCH),
        )

        fcmService.sendAlarms(listOf("ok", "uninstalled", "busy", "other-project"), "제목", "본문")

        verify(exactly = 1) { userDeviceTokenService.deleteTokens(listOf("uninstalled", "other-project")) }
    }

    @Test
    @DisplayName("모두 성공하면 토큰을 지우지 않는다")
    fun keepsTokensWhenAllSucceed() {
        every { firebaseMessaging.sendEach(any<List<Message>>()) } returns batchResponse(success(), success())

        fcmService.sendAlarms(listOf("a", "b"), "제목", "본문")

        verify(exactly = 0) { userDeviceTokenService.deleteTokens(any()) }
    }

    @Test
    @DisplayName("500개씩 나눠 보내고 중복 토큰은 한 번만 보낸다")
    fun sendsInBatchesOf500() {
        val batchSizes = mutableListOf<Int>()
        val messages = slot<List<Message>>()
        every { firebaseMessaging.sendEach(capture(messages)) } answers {
            batchSizes += messages.captured.size
            batchResponse(*Array(messages.captured.size) { success() })
        }
        val tokens = (1..1001).map { "token-$it" }

        fcmService.sendAlarms(tokens + tokens.take(10), "제목", "본문")

        assertEquals(listOf(500, 500, 1), batchSizes)
    }

    @Test
    @DisplayName("발송 자체가 실패해도 예외를 던지지 않고 토큰도 지우지 않는다")
    fun swallowsSendException() {
        every { firebaseMessaging.sendEach(any<List<Message>>()) } throws IllegalStateException("network")

        assertDoesNotThrow { fcmService.sendAlarms(listOf("a"), "제목", "본문") }
        verify(exactly = 0) { userDeviceTokenService.deleteTokens(any()) }
    }

    @Test
    @DisplayName("토큰 삭제가 실패해도 예외를 던지지 않는다")
    fun swallowsDeleteException() {
        every { firebaseMessaging.sendEach(any<List<Message>>()) } returns
            batchResponse(failure(MessagingErrorCode.UNREGISTERED))
        every { userDeviceTokenService.deleteTokens(any()) } throws IllegalStateException("db")

        assertDoesNotThrow { fcmService.sendAlarms(listOf("a"), "제목", "본문") }
    }

    @Test
    @DisplayName("폰이 글을 더하는 알림은 iOS 에는 고칠 수 있는 알림으로, 안드로이드에는 앱이 띄우도록 data 로만 보낸다")
    fun sendsAlarmsToCompleteByApp() {
        val message = sentMessage {
            fcmService.sendAlarmsToComplete(listOf("a"), "가람병원 내일 면접", "1월 14일", mapOf("type" to "job_interview", "link" to "/job-applications/42"))
        }

        assertEquals(false, message.has("notification"))
        assertEquals(false, message["android"].has("notification"))
        assertEquals("high", message["android"]["priority"].asText())
        assertEquals(
            mapOf("title" to "가람병원 내일 면접", "body" to "1월 14일", "type" to "job_interview", "link" to "/job-applications/42"),
            message["data"].fields().asSequence().associate { (key, value) -> key to value.asText() },
        )
        assertEquals("alert", message["apns"]["headers"]["apns-push-type"].asText())
        val aps = message["apns"]["payload"]["aps"]
        assertEquals("가람병원 내일 면접", aps["alert"]["title"].asText())
        assertEquals("1월 14일", aps["alert"]["body"].asText())
        assertEquals(1, aps["mutable-content"].asInt())
        assertEquals("default", aps["sound"].asText())
    }

    @Test
    @DisplayName("그 시간 안에 알아야 하는 알림은 방해 금지 중에도 띄우게 하고, 그동안 닿지 못하면 버린다")
    fun sendsTimeSensitiveAlarms() {
        val expiresAt = Instant.now().plusSeconds(3_600).epochSecond
        val messages = listOf(
            sentMessage { fcmService.sendAlarms(listOf("a"), "제목", "본문", timeSensitiveFor = Duration.ofHours(1)) },
            sentMessage { fcmService.sendAlarmsToComplete(listOf("a"), "제목", "본문", timeSensitiveFor = Duration.ofHours(1)) },
        )

        messages.forEach { message ->
            assertEquals("time-sensitive", message["apns"]["payload"]["aps"]["interruption-level"].asText())
            assertTrue(message["apns"]["headers"]["apns-expiration"].asLong() in expiresAt..expiresAt + 5)
            assertEquals("3600s", message["android"]["ttl"].asText())
        }
    }

    @Test
    @DisplayName("보통 알림에는 시간을 정하지 않는다")
    fun sendsAlarmsWithoutTimeLimit() {
        val message = sentMessage { fcmService.sendAlarms(listOf("a"), "제목", "본문") }

        assertEquals(false, message["apns"]["payload"]["aps"].has("interruption-level"))
        assertEquals(false, message["apns"]["headers"].has("apns-expiration"))
        assertEquals(false, message["android"].has("ttl"))
        assertEquals("high", message["android"]["priority"].asText())
    }

    @Test
    @DisplayName("조용한 푸시는 알림 없이 종류만 담아 보낸다")
    fun sendsSilentlyWithoutNotification() {
        val message = sentMessage { fcmService.sendSilently(listOf("a"), SilentPushType.DEVICE_SIGNED_OUT) }

        assertEquals("device_signed_out", message["data"]["type"].asText())
        assertEquals(false, message.has("notification"))
        assertEquals("background", message["apns"]["headers"]["apns-push-type"].asText())
        assertEquals("5", message["apns"]["headers"]["apns-priority"].asText())
        assertEquals("normal", message["android"]["priority"].asText())
    }

    /** [send] 가 FCM 에 보낸 메시지 하나 */
    private fun sentMessage(send: () -> Unit): JsonNode {
        val messages = slot<List<Message>>()
        every { firebaseMessaging.sendEach(capture(messages)) } returns batchResponse(success())
        send()
        return ObjectMapper().readTree(GsonFactory.getDefaultInstance().toString(messages.captured.single()))
    }

    private fun success(): SendResponse = mockk { every { isSuccessful } returns true }

    private fun failure(errorCode: MessagingErrorCode): SendResponse {
        val exception = mockk<FirebaseMessagingException> {
            every { messagingErrorCode } returns errorCode
            every { message } returns errorCode.name
        }
        return mockk {
            every { isSuccessful } returns false
            every { this@mockk.exception } returns exception
        }
    }

    private fun batchResponse(vararg responses: SendResponse): BatchResponse = mockk {
        every { this@mockk.responses } returns responses.toList()
        every { successCount } returns responses.count { it.isSuccessful }
        every { failureCount } returns responses.count { !it.isSuccessful }
    }
}
