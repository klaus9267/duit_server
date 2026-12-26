package duit.server.domain.report.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.report.entity.UserReport
import duit.server.domain.report.entity.UserReportReason
import duit.server.domain.report.entity.UserReportStatus
import duit.server.domain.user.entity.User
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils.setField
import java.time.LocalDateTime

@DisplayName("UserReportNotices - 신고를 확인한 뒤의 알림")
class UserReportNoticesTest {

    private val messageAlarmService = mockk<MessageAlarmService>()
    private val notices = UserReportNotices(discordService = mockk(), messageAlarmService = messageAlarmService)

    @Test
    fun `결과를 신고한 사람에게 알리고, 누구를 신고했는지는 적지 않는다`() {
        val sent = mutableListOf<AlarmMessage>()
        every { messageAlarmService.send(any(), any()) } answers { sent += firstArg<List<AlarmMessage>>() }

        listOf(UserReportStatus.ACTION_TAKEN, UserReportStatus.NO_VIOLATION).forEach {
            notices.handled(report(reporter = TestFixtures.user().apply { setField(this, "id", 1L) }, result = it))
        }

        assertThat(sent.map { it.userId to it.type }.toSet()).containsExactly(1L to AlarmType.USER_REPORT_RESULT)
        assertThat(sent.map { it.body }).containsExactly(
            "확인하고 조치했어요. 알려 주셔서 고마워요",
            "살펴봤지만 문제를 찾지 못했어요. 계속 불편하면 다시 알려 주세요",
        )
        assertThat(sent.flatMap { listOf(it.title, it.body, it.link) }).noneMatch { REPORTED_NAME in it }
    }

    @Test
    fun `신고한 사람이 탈퇴했으면 보내지 않는다`() {
        notices.handled(report(reporter = null, result = UserReportStatus.ACTION_TAKEN))

        verify(exactly = 0) { messageAlarmService.send(any(), any()) }
    }

    private fun report(reporter: User?, result: UserReportStatus): UserReport {
        val now = LocalDateTime.now()
        return UserReport(
            reporter = reporter,
            reported = TestFixtures.user(),
            reason = UserReportReason.HARASSMENT,
            reportedName = REPORTED_NAME,
            createdAt = now,
        ).apply { handle(result, now) }
    }

    companion object {
        private const val REPORTED_NAME = "불쾌한 이름"
    }
}
