package duit.server.domain.alarm.entity

import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("Alarm")
class AlarmTest {

    private val user = TestFixtures.user()
    private val event = TestFixtures.event(host = TestFixtures.host())

    @Test
    fun `대상은 많아야 하나다`() {
        assertThatThrownBy { Alarm(user = user, event = event, jobPosting = TestFixtures.jobPosting(), type = AlarmType.EVENT_START, title = "제목") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `대상이 없으면 제목이 있어야 한다`() {
        assertThatThrownBy { Alarm(user = user, type = AlarmType.JOB_CHANGED) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Alarm(user = user, type = AlarmType.JOB_CHANGED, title = " ") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThat(Alarm(user = user, type = AlarmType.JOB_CHANGED, title = "제목").title).isEqualTo("제목")
    }

    @Test
    fun `다시 올리면 안 읽은 새 알람이 되고 글과 미뤄 둔 푸시도 이번 것으로 바뀐다`() {
        val now = LocalDateTime.of(2026, 12, 29, 9, 0)
        val alarm = Alarm(user = user, event = event, type = AlarmType.RECRUITMENT_END, isRead = true, title = "마감 3일 전", body = "12월 30일까지", pushPending = true)

        alarm.raiseAgain(now, "마감 하루 전", "12월 30일 18시까지")

        assertThat(alarm.createdAt).isEqualTo(now)
        assertThat(alarm.isRead).isFalse()
        assertThat(alarm.title).isEqualTo("마감 하루 전")
        assertThat(alarm.body).isEqualTo("12월 30일 18시까지")
        assertThat(alarm.pushPending).isFalse()

        alarm.raiseAgain(now.plusDays(1))
        assertThat(alarm.title).isNull()
        assertThat(alarm.body).isNull()
    }

    @Test
    fun `이미 배포된 앱에 주는 종류는 늘리지 않는다`() {
        assertThat(V2_VOLUNTEER_INBOX_ALARM_TYPES).containsExactlyInAnyOrder(
            AlarmType.EVENT_START,
            AlarmType.RECRUITMENT_START,
            AlarmType.RECRUITMENT_END,
            AlarmType.EVENT_SUBSCRIPTION_KEYWORD,
            AlarmType.EVENT_SUBSCRIPTION_HOST,
            AlarmType.EVENT_SUBSCRIPTION_TYPE,
            AlarmType.JOB_SUBSCRIPTION_KEYWORD,
            AlarmType.JOB_SUBSCRIPTION_COMPANY,
            AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION,
            AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD,
            AlarmType.VOLUNTEER_SUBSCRIPTION_REGION,
            AlarmType.VOLUNTEER_RECRUITMENT_END,
            AlarmType.VOLUNTEER_RECRUITMENT_START,
        )
        assertThat(V2_INBOX_ALARM_TYPES.filter { it.name.startsWith("VOLUNTEER_") }).isEmpty()
        assertThat(V1_INBOX_ALARM_TYPES.filter { it.name.startsWith("VOLUNTEER_") || it.name.startsWith("JOB_") }).isEmpty()
    }
}
