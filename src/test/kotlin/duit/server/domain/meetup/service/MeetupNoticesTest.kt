package duit.server.domain.meetup.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupAnswer
import duit.server.domain.meetup.entity.MeetupPlan
import duit.server.domain.profile.service.PublicProfileService
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.util.ReflectionTestUtils.setField
import java.time.LocalDate

@DisplayName("MeetupNotices - 약속 알림의 글")
class MeetupNoticesTest {

    private val messageAlarmService = mockk<MessageAlarmService>()
    private val notices = MeetupNotices(
        messageAlarmService,
        mockk<PublicProfileService> {
            every { nameOf(HOST) } returns "강채린"
            every { nameOf(GUEST) } returns "정수아"
        },
    )
    private val sent = mutableListOf<AlarmMessage>()

    init {
        every { messageAlarmService.send(any(), any()) } answers { sent += firstArg<List<AlarmMessage>>() }
    }

    @Test
    fun `볼지 물을 때는 내가 언제 비는지도 적는다`() {
        val asked = listOf(null to null, 840 to null, null to 1110, 600 to 900)
            .map { (from, until) -> bodyOf(MeetupPlan(settled = false, freeFromMinute = from, freeUntilMinute = until)) }

        assertThat(asked).containsExactly(
            "1월 3일(일)에 볼래? 나는 하루 종일 비어.",
            "1월 3일(일)에 볼래? 나는 14시부터 비어.",
            "1월 3일(일)에 볼래? 나는 18시 30분 전까지 비어.",
            "1월 3일(일)에 볼래? 나는 10시부터 15시까지 비어.",
        )
        assertThat(sent.map { it.title }.toSet()).containsExactly("강채린님이 물어봤어요")
    }

    @Test
    fun `적어 둔 약속, 취소, 답은 저마다 다른 글로 알리고 모두 그날을 연다`() {
        val settled = meetup(MeetupPlan(settled = true))
        notices.invited(settled, listOf(GUEST))
        notices.cancelled(settled, listOf(GUEST))
        MeetupAnswer.entries.forEach { notices.answered(settled, GUEST, it) }

        assertThat(sent).containsExactly(
            message(GUEST, AlarmType.MEETUP_SETTLED, "강채린님과 약속이 생겼어요", "1월 3일(일)에 만나요"),
            message(GUEST, AlarmType.MEETUP_CANCELLED, "1월 3일(일) 약속이 취소됐어요", "강채린님이 취소했어요"),
            message(HOST, AlarmType.MEETUP_ANSWERED, "정수아님이 좋대요", "1월 3일(일)에 볼 수 있어요"),
            message(HOST, AlarmType.MEETUP_ANSWERED, "정수아님은 어렵대요", "1월 3일(일)에는 볼 수 없어요"),
        )
    }

    @Test
    fun `알릴 사람이 없으면 보내지 않는다`() {
        notices.invited(meetup(MeetupPlan(settled = false)), emptyList())
        notices.cancelled(meetup(MeetupPlan(settled = true)), emptyList())

        verify(exactly = 0) { messageAlarmService.send(any(), any()) }
    }

    private fun bodyOf(plan: MeetupPlan): String {
        notices.invited(meetup(plan), listOf(GUEST))
        return sent.last().body
    }

    private fun meetup(plan: MeetupPlan) =
        Meetup(user = TestFixtures.user().apply { setField(this, "id", HOST) }, meetOn = LocalDate.of(2027, 1, 3), plan = plan)

    private fun message(userId: Long, type: AlarmType, title: String, body: String) =
        AlarmMessage(userId, type, title, body, link = "/meetups/2027-01-03")

    companion object {
        private const val HOST = 1L
        private const val GUEST = 2L
    }
}
