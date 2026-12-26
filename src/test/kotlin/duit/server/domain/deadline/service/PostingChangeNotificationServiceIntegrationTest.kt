package duit.server.domain.deadline.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.event.dto.EventUpdateRequest
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.service.EventService
import duit.server.domain.host.entity.Host
import duit.server.domain.job.dto.JobDeadline
import duit.server.domain.job.dto.JobDeadlineChange
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("PostingChangeNotificationService - 북마크한 공고가 바뀔 때")
class PostingChangeNotificationServiceIntegrationTest : IntegrationTestSupport() {

    @MockkBean
    private lateinit var pushSender: SubscriptionPushSender

    @Autowired
    private lateinit var service: PostingChangeNotificationService

    @Autowired
    private lateinit var eventService: EventService

    @Autowired
    private lateinit var alarmRepository: AlarmRepository

    private val pushes = mutableListOf<SubscriptionPush>()
    private val before = LocalDate.now().plusDays(4)
    private val after = LocalDate.now().plusDays(11)
    private var sequence = 0

    @BeforeEach
    fun setUp() {
        pushes.clear()
        every { pushSender.sendAfterCommit(any()) } answers { pushes += firstArg<List<SubscriptionPush>>() }
    }

    private fun <T : Any> save(entity: T): T = entity.also(entityManager::persist)

    private fun user(settings: AlarmSettings? = AlarmSettings(), withDevice: Boolean = true): User {
        val key = "change-${sequence++}"
        return save(TestFixtures.user(nickname = key, providerId = key, alarmSettings = settings, deviceToken = key.takeIf { withDevice }))
    }

    private fun muted(user: User): User = user.also { save(DeadlineFixtures.settings(it, postingChanged = false)) }

    private fun flushAndClear() {
        entityManager.flush()
        entityManager.clear()
    }

    private fun alarmsOf(user: User): List<Alarm> {
        flushAndClear()
        return alarmRepository.findAll().filter { it.user.id == user.id }
    }

    private fun dateText(date: LocalDate) = "${date.monthValue}월 ${date.dayOfMonth}일"

    @Nested
    @DisplayName("채용공고")
    inner class JobPostings {

        private fun posting(companyName: String = "가람대학교병원", isActive: Boolean = true, jobsCd: String = "304000") = save(
            TestFixtures.jobPosting(
                title = "2027년 상반기 신규간호사 채용",
                companyName = companyName,
                jobsCd = jobsCd,
                expiresAt = after.atStartOfDay(),
                isActive = isActive,
            )
        )

        private fun hospitalPosting(original: JobPosting? = null) = save(
            TestFixtures.hospitalJobPosting(hospitalName = "가람대학교병원", expiresAt = after.atStartOfDay(), duplicateOfId = original?.id)
        )

        private fun bookmark(user: User, posting: JobPosting) = save(TestFixtures.jobBookmark(user, posting))

        private fun fixed(date: LocalDate) = JobDeadline(CloseType.FIXED, date)

        private val untilFilled = JobDeadline(CloseType.ON_HIRE, null)

        private fun change(
            posting: JobPosting,
            deadline: JobDeadlineChange? = JobDeadlineChange(fixed(before), fixed(after)),
            requirementsChanged: Boolean = false,
        ) = JobPostingChange(posting.id!!, deadline, requirementsChanged)

        private fun notify(vararg changes: JobPostingChange) {
            flushAndClear()
            service.notifyJobPostingsChanged(changes.toList())
        }

        @Test
        fun `마감일이 바뀌면 앞뒤 날짜를 남기고, 푸시에는 어느 기관인지 함께 적는다`() {
            val nurse = user()
            val posting = posting().also { bookmark(nurse, it) }

            notify(change(posting))

            val alarm = alarmsOf(nurse).single()
            assertThat(alarm.type).isEqualTo(AlarmType.JOB_CHANGED)
            assertThat(alarm.jobPosting?.id).isEqualTo(posting.id)
            assertThat(alarm.title).isEqualTo("채용 마감일이 바뀌었어요")
            assertThat(alarm.body).isEqualTo("${dateText(before)} → ${dateText(after)}")
            assertThat(alarm.isRead).isFalse()
            assertThat(pushes).containsExactly(
                SubscriptionPush(
                    userId = nurse.id!!,
                    title = "채용 마감일이 바뀌었어요",
                    body = "가람대학교병원 · ${dateText(before)} → ${dateText(after)}",
                    data = mapOf("type" to "job_changed", "jobPostingId" to posting.id.toString(), "alarmId" to alarm.id.toString()),
                )
            )
        }

        @Test
        fun `자격만 바뀌면 공고 제목을, 둘 다 바뀌면 마감일과 자격을 함께, 날짜가 없는 마감은 채용시까지로 적는다`() {
            val (requirements, both, untilFilled) = (1..3).map { user() to posting() }
                .onEach { (user, posting) -> bookmark(user, posting) }

            notify(
                change(requirements.second, deadline = null, requirementsChanged = true),
                change(both.second, requirementsChanged = true),
                change(untilFilled.second, deadline = JobDeadlineChange(fixed(before), this.untilFilled)),
            )

            assertThat(alarmsOf(requirements.first).single().let { it.title to it.body })
                .isEqualTo("지원 자격이 바뀌었어요" to "2027년 상반기 신규간호사 채용")
            assertThat(alarmsOf(both.first).single().let { it.title to it.body })
                .isEqualTo("공고 내용이 바뀌었어요" to "마감일 ${dateText(before)} → ${dateText(after)} · 지원 자격")
            assertThat(alarmsOf(untilFilled.first).single().let { it.title to it.body })
                .isEqualTo("채용 마감일이 바뀌었어요" to "${dateText(before)} → 채용시까지")
        }

        @Test
        fun `공고가 바뀔 때를 끈 사람, 푸시나 북마크 알림을 끈 사람, 북마크하지 않은 사람에게는 알리지 않는다`() {
            val posting = posting()
            val receivers = listOf(
                user(),
                // 다른 마감 알림을 모두 꺼도 바뀐 공고는 받는다
                user().also { save(DeadlineFixtures.settings(it, daysBefore = emptySet(), applicationStart = false)) },
            )
            val others = listOf(
                muted(user()),
                user(AlarmSettings(push = false)),
                user(AlarmSettings(bookmark = false)),
                user(settings = null),
            )
            (receivers + others).forEach { bookmark(it, posting) }
            val stranger = user()

            notify(change(posting))

            receivers.forEach { assertThat(alarmsOf(it)).hasSize(1) }
            (others + stranger).forEach { assertThat(alarmsOf(it)).isEmpty() }
            assertThat(pushes.map { it.userId }).containsExactlyInAnyOrderElementsOf(receivers.map { it.id!! })
        }

        @Test
        fun `같은 공고가 또 바뀌면 있던 알람을 새 내용으로 다시 올린다`() {
            val nurse = user()
            val posting = posting().also { bookmark(nurse, it) }
            notify(change(posting))
            val first = alarmsOf(nurse).single()
            entityManager.createQuery("UPDATE Alarm a SET a.isRead = true, a.createdAt = :past WHERE a.id = :id")
                .setParameter("past", LocalDateTime.now().minusDays(2)).setParameter("id", first.id).executeUpdate()

            notify(change(posting, deadline = null, requirementsChanged = true))

            val again = alarmsOf(nurse).single()
            assertThat(again.id).isEqualTo(first.id)
            assertThat(again.title).isEqualTo("지원 자격이 바뀌었어요")
            assertThat(again.isRead).isFalse()
            assertThat(again.createdAt).isAfter(LocalDateTime.now().minusMinutes(5))
            assertThat(pushes).hasSize(2)
        }

        @Test
        fun `같은 공고를 두 출처에서 북마크했으면 우선 출처의 변경만 한 번 알린다`() {
            val original = posting()
            val copy = hospitalPosting(original)
            val both = user().also { bookmark(it, copy) }.also { bookmark(it, original) }
            val copyOnly = user().also { bookmark(it, copy) }

            notify(change(copy, deadline = JobDeadlineChange(fixed(before.plusDays(1)), fixed(after.plusDays(1)))), change(original))

            assertThat(alarmsOf(both).map { it.jobPosting?.id to it.body })
                .containsExactly(original.id to "${dateText(before)} → ${dateText(after)}")
            assertThat(alarmsOf(copyOnly).map { it.jobPosting?.id }).containsExactly(copy.id)
            assertThat(pushes).hasSize(2)
        }

        @Test
        fun `한 사람이 북마크한 공고가 여럿 바뀌면 알람은 저마다, 푸시는 한 건으로 묶는다`() {
            val nurse = user()
            val postings = listOf("가람대학교병원", "나래병원", "다온병원").map { name -> posting(name).also { bookmark(nurse, it) } }

            notify(*postings.map { change(it) }.toTypedArray())

            assertThat(alarmsOf(nurse)).hasSize(3)
            with(pushes.single()) {
                assertThat(title).isEqualTo("북마크한 공고 3건이 바뀌었어요")
                assertThat(data).isEqualTo(mapOf("type" to "subscription_digest", "count" to "3", "tab" to "job"))
            }
        }

        @Test
        fun `알리기 전에 내려간 공고와 간호사를 뽑지 않는 공고는 알리지 않는다`() {
            val nurse = user()
            val closed = posting(isActive = false).also { bookmark(nurse, it) }
            val assistants = posting(jobsCd = "307500").also { bookmark(nurse, it) }

            notify(change(closed), change(assistants))

            assertThat(alarmsOf(nurse)).isEmpty()
            assertThat(pushes).isEmpty()
        }
    }

    @Nested
    @DisplayName("행사")
    inner class Events {

        private lateinit var host: Host

        @BeforeEach
        fun setUp() {
            host = save(TestFixtures.host(name = "변경 알림 주최"))
        }

        private fun event(
            recruitmentEndAt: LocalDateTime? = before.atTime(18, 0),
            status: EventStatus = EventStatus.RECRUITING,
            statusGroup: EventStatusGroup = EventStatusGroup.ACTIVE,
        ) = save(DeadlineFixtures.openEvent(host, recruitmentEndAt = recruitmentEndAt, status = status, statusGroup = statusGroup))

        private fun bookmark(user: User, event: Event, isAddedToCalendar: Boolean = false) =
            save(TestFixtures.bookmark(user, event, isAddedToCalendar))

        /** 관리자가 행사를 고치는 것과 같은 길로 부른다 */
        private fun changeDeadline(event: Event, recruitmentEndAt: LocalDateTime?) {
            flushAndClear()
            eventService.updateEvent(
                event.id!!,
                EventUpdateRequest(
                    title = event.title,
                    startAt = event.startAt,
                    endAt = event.endAt,
                    recruitmentStartAt = event.recruitmentStartAt,
                    recruitmentEndAt = recruitmentEndAt,
                    uri = event.uri,
                    eventType = "CONFERENCE",
                    hostId = host.id,
                ),
                eventThumbnail = null,
                hostThumbnail = null,
            )
        }

        @Test
        fun `행사를 고쳐 모집 마감 날짜가 바뀌면 북마크한 사람에게 알리고, 또 바뀌면 같은 알람을 다시 올린다`() {
            val nurse = user()
            val event = event().also { bookmark(nurse, it) }

            changeDeadline(event, after.atTime(18, 0))

            val alarm = alarmsOf(nurse).single()
            assertThat(alarm.type).isEqualTo(AlarmType.EVENT_CHANGED)
            assertThat(alarm.title).isEqualTo("모집 마감일이 바뀌었어요")
            assertThat(alarm.body).isEqualTo("${dateText(before)} → ${dateText(after)}")
            assertThat(pushes).containsExactly(
                SubscriptionPush(
                    userId = nurse.id!!,
                    title = "모집 마감일이 바뀌었어요",
                    body = "${event.title} · ${dateText(before)} → ${dateText(after)}",
                    data = mapOf("type" to "event_changed", "eventId" to event.id.toString(), "alarmId" to alarm.id.toString()),
                )
            )

            changeDeadline(event, after.plusDays(1).atTime(18, 0))

            assertThat(alarmsOf(nurse).map { it.id to it.body })
                .containsExactly(alarm.id to "${dateText(after)} → ${dateText(after.plusDays(1))}")
        }

        @Test
        fun `받는 사람은 행사 시작 알림과 같고, 공고가 바뀔 때를 끈 사람은 뺀다`() {
            val event = event()
            val bookmarked = user().also { bookmark(it, event) }
            val calendarOnly = user(AlarmSettings(bookmark = false, calendar = true)).also { bookmark(it, event, isAddedToCalendar = true) }
            val others = listOf(
                user(AlarmSettings(bookmark = false, calendar = true)).also { bookmark(it, event) },
                user(AlarmSettings(push = false)).also { bookmark(it, event) },
                user(withDevice = false).also { bookmark(it, event) },
                muted(user()).also { bookmark(it, event) },
                user(),
            )

            changeDeadline(event, after.atTime(18, 0))

            listOf(bookmarked, calendarOnly).forEach { assertThat(alarmsOf(it)).hasSize(1) }
            others.forEach { assertThat(alarmsOf(it)).isEmpty() }
        }

        @Test
        fun `시각만 바뀌거나, 마감일이 새로 생기거나 없어지거나, 지난 날로 바뀌면 알리지 않는다`() {
            val nurse = user()
            val sameDay = event().also { bookmark(nurse, it) }
            val appeared = event(recruitmentEndAt = null).also { bookmark(nurse, it) }
            val disappeared = event().also { bookmark(nurse, it) }
            val passed = event().also { bookmark(nurse, it) }

            changeDeadline(sameDay, before.atTime(23, 0))
            changeDeadline(appeared, after.atTime(18, 0))
            changeDeadline(disappeared, null)
            changeDeadline(passed, LocalDate.now().minusDays(1).atTime(18, 0))

            assertThat(alarmsOf(nurse)).isEmpty()
            assertThat(pushes).isEmpty()
        }

        @Test
        fun `아직 승인하지 않은 행사는 알리지 않는다`() {
            val nurse = user()
            val pending = event(status = EventStatus.PENDING, statusGroup = EventStatusGroup.PENDING).also { bookmark(nurse, it) }

            changeDeadline(pending, after.atTime(18, 0))

            assertThat(alarmsOf(nurse)).isEmpty()
        }
    }
}
