package duit.server.domain.subscription.service.push

import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserTokenRow
import duit.server.infrastructure.external.firebase.FCMService
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("SubscriptionPushSender - 기기마다 보내는 방법")
class SubscriptionPushSenderTest {

    private val fcmService = mockk<FCMService>(relaxed = true)
    private val userDeviceTokenRepository = mockk<UserDeviceTokenRepository>()
    private val sender = SubscriptionPushSender(userDeviceTokenRepository, fcmService, Runnable::run)

    private val data = mapOf("type" to "job_interview")

    private fun push(userId: Long, completedByApp: Boolean) =
        SubscriptionPush(userId, title = "내일 면접", body = "1월 14일", data = data, completedByApp = completedByApp)

    @BeforeEach
    fun setUp() {
        every { userDeviceTokenRepository.findAllByUserIdIn(any()) } answers {
            firstArg<Collection<Long>>().filter { it != NO_DEVICE }.flatMap {
                listOf(UserTokenRow(it, "old-$it", loginDeviceId = null), UserTokenRow(it, "new-$it", loginDeviceId = it * 10))
            }
        }
    }

    @Test
    fun `폰이 글을 더하는 알림은 그것을 아는 앱에만 그렇게 보내고 나머지에는 그냥 보낸다`() {
        sender.sendAfterCommit(listOf(push(1, completedByApp = true)))

        verify(exactly = 1) { fcmService.sendAlarmsToComplete(listOf("new-1"), "내일 면접", "1월 14일", data) }
        verify(exactly = 1) { fcmService.sendAlarms(listOf("old-1"), "내일 면접", "1월 14일", data) }
        confirmVerified(fcmService)
    }

    @Test
    fun `알아야 할 시간이 정해진 알림은 어느 앱에든 그 시간을 함께 보낸다`() {
        val hour = Duration.ofHours(1)
        sender.sendAfterCommit(listOf(push(1, completedByApp = true).copy(timeSensitiveFor = hour)))

        verify(exactly = 1) { fcmService.sendAlarmsToComplete(listOf("new-1"), "내일 면접", "1월 14일", data, hour) }
        verify(exactly = 1) { fcmService.sendAlarms(listOf("old-1"), "내일 면접", "1월 14일", data, hour) }
        confirmVerified(fcmService)
    }

    @Test
    fun `그 밖의 알림은 모든 기기에 한 번에 보내고, 기기가 없는 사람은 건너뛴다`() {
        sender.sendAfterCommit(listOf(push(1, completedByApp = false), push(NO_DEVICE, completedByApp = true)))

        verify(exactly = 1) { fcmService.sendAlarms(listOf("old-1", "new-1"), "내일 면접", "1월 14일", data) }
        confirmVerified(fcmService)
    }

    private companion object {
        const val NO_DEVICE = 9L
    }
}
