package duit.server.domain.subscription.service

import duit.server.support.fixture.EventTypeFixtures
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.repository.UserJobPostingKey
import duit.server.domain.event.entity.Event
import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.matcher.EventSubscriptionMatcher
import duit.server.domain.subscription.service.matcher.JobSubscriptionMatcher
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

@DisplayName("SubscriptionNotificationService 단위 테스트")
class SubscriptionNotificationServiceUnitTest {

    private val subscriptionRepository = mockk<SubscriptionRepository>()
    private val alarmRepository = mockk<AlarmRepository>()
    private val pushSender = mockk<SubscriptionPushSender>()
    private val savedAlarms = mutableListOf<Alarm>()
    private val sentPushes = mutableListOf<SubscriptionPush>()
    private var nextAlarmId = 1L

    @BeforeEach
    fun setUp() {
        every { subscriptionRepository.findAllByType(any()) } returns emptyList()
        every { subscriptionRepository.findAllByTypeAndHostIdIn(any(), any()) } returns emptyList()
        every { subscriptionRepository.findAllByTypeAndEventType(any(), any()) } returns emptyList()
        every { subscriptionRepository.findAllByTypeAndEventTypeAndLegacyMatchTrue(any(), any()) } returns emptyList()
        every { subscriptionRepository.findAllByTypeAndCompanyIdIn(any(), any()) } returns emptyList()
        every { alarmRepository.findUserIdsByEventIdAndTypeIn(any(), any()) } returns emptyList()
        every { alarmRepository.findUserJobPostingKeys(any(), any()) } returns emptyList()
        every { alarmRepository.saveAll(any<List<Alarm>>()) } answers {
            firstArg<List<Alarm>>().onEach { alarm ->
                setField(alarm, "id", nextAlarmId++)
                savedAlarms += alarm
            }
        }
        val pushes = slot<List<SubscriptionPush>>()
        every { pushSender.sendAfterCommit(capture(pushes)) } answers { sentPushes += pushes.captured }
    }

    /** 기본 유형에 운영자가 추가한 인턴십(옛 앱에는 연수로 보인다)까지 있는 유형 목록 */
    private val eventTypes = EventTypeFixtures.catalog(EventTypeFixtures.snapshot(EventTypeFixtures.INTERNSHIP))

    /** [now]: 알람을 만드는 시각. 기본은 조용한 시간이 아닌 낮 */
    private fun service(now: LocalDateTime = LocalDateTime.of(2026, 12, 12, 14, 0)) = SubscriptionNotificationService(
        EventSubscriptionMatcher(subscriptionRepository, eventTypes),
        JobSubscriptionMatcher(subscriptionRepository),
        alarmRepository,
        pushSender,
        PushQuietHours(enabled = true, clock = Clock.fixed(now.atZone(ZONE).toInstant(), ZONE)),
        SubscriptionLabels(eventTypes),
    )

    @Nested
    @DisplayName("행사 승인")
    inner class EventApproved {

        private val firstHost = Host(id = 1L, name = "첫번째 주최")
        private val secondHost = Host(id = 2L, name = "두번째 주최")
        private val event = Event(
            id = 100L,
            title = "공동 주최 AI 컨퍼런스",
            startAt = LocalDateTime.now().plusDays(7),
            endAt = null,
            recruitmentStartAt = null,
            recruitmentEndAt = null,
            uri = "https://example.com",
            thumbnail = null,
            eventType = "CONFERENCE",
            hosts = listOf(firstHost, secondHost),
        )

        @Test
        fun `EVENT_HOST 알림 본문에는 행사의 첫 번째 주최가 아니라 사용자가 구독한 주최 이름이 들어간다`() {
            val user = user(10L)
            every { subscriptionRepository.findAllByTypeAndHostIdIn(SubscriptionType.EVENT_HOST, any()) } returns
                listOf(Subscription(id = 1000L, user = user, type = SubscriptionType.EVENT_HOST, host = secondHost))

            service().notifyOnEventApproved(event)

            val push = sentPushes.single()
            assertThat(push.body).startsWith("두번째 주최에서")
            assertThat(push.data).containsEntry("type", "event_subscription_host")
                .containsEntry("eventId", "100")
                .containsEntry("subscriptionId", "1000")
                .containsEntry("alarmId", savedAlarms.single().id.toString())
            assertThat(savedAlarms.single().subscriptionLabel).isEqualTo("두번째 주최")
        }

        @Test
        fun `주최·키워드·유형에 모두 걸린 사용자는 주최 사유로 알람 한 건, 푸시 한 건만 받는다`() {
            val user = user(10L)
            every { subscriptionRepository.findAllByType(SubscriptionType.EVENT_KEYWORD) } returns
                listOf(Subscription(id = 1L, user = user, type = SubscriptionType.EVENT_KEYWORD, keyword = "ai"))
            every { subscriptionRepository.findAllByTypeAndHostIdIn(SubscriptionType.EVENT_HOST, any()) } returns
                listOf(Subscription(id = 2L, user = user, type = SubscriptionType.EVENT_HOST, host = firstHost))
            every { subscriptionRepository.findAllByTypeAndEventType(SubscriptionType.EVENT_TYPE, "CONFERENCE") } returns
                listOf(Subscription(id = 3L, user = user, type = SubscriptionType.EVENT_TYPE, eventType = "CONFERENCE"))

            service().notifyOnEventApproved(event)

            assertThat(savedAlarms).singleElement().satisfies({ alarm ->
                assertThat(alarm.type).isEqualTo(AlarmType.EVENT_SUBSCRIPTION_HOST)
            })
            assertThat(sentPushes).hasSize(1)
        }

        @Test
        fun `이미 이 행사의 구독 알람을 받은 사용자는 건너뛴다`() {
            val user = user(10L)
            every { subscriptionRepository.findAllByTypeAndHostIdIn(SubscriptionType.EVENT_HOST, any()) } returns
                listOf(Subscription(id = 2L, user = user, type = SubscriptionType.EVENT_HOST, host = firstHost))
            every { alarmRepository.findUserIdsByEventIdAndTypeIn(100L, any()) } returns listOf(10L)

            service().notifyOnEventApproved(event)

            assertThat(savedAlarms).isEmpty()
            assertThat(sentPushes).isEmpty()
        }

        @Test
        fun `푸시 알림을 켜지 않은 사용자는 알림함에만 남고 푸시는 받지 않는다`() {
            val pushOn = user(9L, push = true)
            val pushOff = user(10L, push = false)
            // 값이 없는 예전 사용자: 앱 설정 화면이 꺼짐으로 보여 주고, 북마크 알림도 보내지 않는다
            val pushUnset = user(11L, push = null)
            // 네 칸이 모두 비어 Hibernate 가 설정을 null 로 읽은 예전 사용자
            val settingsUnset = User(id = 12L, nickname = "구독자12", alarmSettings = null)
            every { subscriptionRepository.findAllByTypeAndHostIdIn(SubscriptionType.EVENT_HOST, any()) } returns listOf(
                Subscription(id = 1L, user = pushOff, type = SubscriptionType.EVENT_HOST, host = firstHost),
                Subscription(id = 2L, user = pushUnset, type = SubscriptionType.EVENT_HOST, host = firstHost),
                Subscription(id = 3L, user = pushOn, type = SubscriptionType.EVENT_HOST, host = firstHost),
                Subscription(id = 4L, user = settingsUnset, type = SubscriptionType.EVENT_HOST, host = firstHost),
            )

            service().notifyOnEventApproved(event)

            assertThat(savedAlarms.map { it.user.id }).containsExactlyInAnyOrder(9L, 10L, 11L, 12L)
            assertThat(savedAlarms).noneMatch(Alarm::pushPending)
            assertThat(sentPushes.map { it.userId }).containsExactly(9L)
        }

        @Test
        fun `조용한 시간에는 푸시를 미뤄 두고 (아침에 보낸다), 푸시를 끈 사용자는 미뤄 두지도 않는다`() {
            val pushOn = user(10L)
            val pushOff = user(11L, push = false)
            every { subscriptionRepository.findAllByTypeAndHostIdIn(SubscriptionType.EVENT_HOST, any()) } returns listOf(
                Subscription(id = 2L, user = pushOn, type = SubscriptionType.EVENT_HOST, host = firstHost),
                Subscription(id = 3L, user = pushOff, type = SubscriptionType.EVENT_HOST, host = firstHost),
            )

            service(now = LocalDateTime.of(2026, 12, 12, 23, 30)).notifyOnEventApproved(event)

            assertThat(savedAlarms.associate { it.user.id to it.pushPending }).containsExactlyInAnyOrderEntriesOf(mapOf(10L to true, 11L to false))
            assertThat(sentPushes).isEmpty()
        }

        @Test
        fun `새 유형의 행사는 그 유형 구독과, 대체 유형을 옛 앱으로 구독한 사람에게 알린다`() {
            val internship = Event(
                id = 101L,
                title = "간호학생 여름 인턴십",
                startAt = LocalDateTime.now().plusDays(7),
                endAt = null,
                recruitmentStartAt = null,
                recruitmentEndAt = null,
                uri = "https://example.com/intern",
                thumbnail = null,
                eventType = "INTERNSHIP",
                hosts = listOf(firstHost),
            )
            every { subscriptionRepository.findAllByTypeAndEventType(SubscriptionType.EVENT_TYPE, "INTERNSHIP") } returns
                listOf(Subscription(id = 5L, user = user(20L), type = SubscriptionType.EVENT_TYPE, eventType = "INTERNSHIP", legacyMatch = false))
            every { subscriptionRepository.findAllByTypeAndEventTypeAndLegacyMatchTrue(SubscriptionType.EVENT_TYPE, "TRAINING") } returns
                listOf(Subscription(id = 6L, user = user(21L), type = SubscriptionType.EVENT_TYPE, eventType = "TRAINING"))

            service().notifyOnEventApproved(internship)

            assertThat(savedAlarms.associate { it.user.id to it.subscriptionLabel })
                .containsExactlyInAnyOrderEntriesOf(mapOf(20L to "인턴십·수련", 21L to "연수"))
        }

        @Test
        fun `기본 유형의 행사는 그 유형 구독에만 알린다 (옛 앱 구독을 따로 찾지 않는다)`() {
            every { subscriptionRepository.findAllByTypeAndEventType(SubscriptionType.EVENT_TYPE, "CONFERENCE") } returns
                listOf(Subscription(id = 7L, user = user(22L), type = SubscriptionType.EVENT_TYPE, eventType = "CONFERENCE"))

            service().notifyOnEventApproved(event)

            assertThat(savedAlarms.map { it.user.id }).containsExactly(22L)
            verify(exactly = 0) { subscriptionRepository.findAllByTypeAndEventTypeAndLegacyMatchTrue(any(), any()) }
        }
    }

    @Nested
    @DisplayName("채용공고 수집")
    inner class JobPostingsCreated {

        private val hospital = Company(id = 7L, corpNm = "한빛대학교병원")

        private fun posting(id: Long, title: String, company: Company = hospital, region: String = "서울 강남구") =
            JobPosting(id = id, wantedAuthNo = "P-$id").apply {
                updateWork24Detail(JobPostingWork24Detail(wantedTitle = title, jobsNm = "간호사", workRegion = region), company)
            }

        @Test
        fun `한 번의 수집에서 여러 공고가 걸리면 알람은 공고마다, 푸시는 사용자당 한 건으로 묶는다`() {
            val many = user(10L)
            val one = user(11L)
            every { subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD) } returns listOf(
                Subscription(id = 1L, user = many, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"),
                Subscription(id = 2L, user = one, type = SubscriptionType.JOB_KEYWORD, keyword = "중환자실"),
            )
            val postings = listOf(
                posting(1L, "병동 간호사 채용"),
                posting(2L, "중환자 실 간호사 모집"),
                posting(3L, "수술실 간호사"),
            )

            service().notifyOnJobPostingsCreated(postings)

            assertThat(savedAlarms.filter { it.user.id == 10L }).hasSize(3)
            assertThat(savedAlarms.filter { it.user.id == 11L }.map { it.jobPosting!!.id }).containsExactly(2L)

            val digest = sentPushes.single { it.userId == 10L }
            assertThat(digest.title).isEqualTo("새 맞춤 채용공고 3건 🔔")
            assertThat(digest.body).isEqualTo("한빛대학교병원 · 수술실 간호사 외 2건")
            assertThat(digest.data).containsEntry("type", SubscriptionPushComposer.DIGEST_TYPE)
                .containsEntry("count", "3")
                .containsEntry("tab", "job")

            val single = sentPushes.single { it.userId == 11L }
            assertThat(single.data).containsEntry("type", "job_subscription_keyword")
                .containsEntry("jobPostingId", "2")
                .containsEntry("subscriptionId", "2")
            assertThat(single.body).isEqualTo("'중환자실' 키워드와 일치하는 새 채용공고: 중환자 실 간호사 모집")
        }

        @Test
        fun `묶음 푸시는 회사 구독으로 걸린 공고 중 가장 최근 공고를 대표로 보여 준다`() {
            val user = user(10L)
            val clinic = Company(id = 8L, corpNm = "새봄의원")
            every { subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD) } returns
                listOf(Subscription(id = 1L, user = user, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"))
            // 먼저 구독한 회사(한빛)의 공고보다 나중에 구독한 회사(새봄)의 공고가 더 최근이다
            every { subscriptionRepository.findAllByTypeAndCompanyIdIn(SubscriptionType.JOB_COMPANY, any()) } returns listOf(
                Subscription(id = 2L, user = user, type = SubscriptionType.JOB_COMPANY, company = hospital),
                Subscription(id = 3L, user = user, type = SubscriptionType.JOB_COMPANY, company = clinic),
            )

            service().notifyOnJobPostingsCreated(
                listOf(
                    posting(1L, "병동 간호사"),
                    posting(2L, "외래 간호조무사", company = clinic),
                    posting(3L, "수술실 간호사", company = Company(id = 9L, corpNm = "다온병원")),
                )
            )

            assertThat(sentPushes.single().body).isEqualTo("새봄의원 · 외래 간호조무사 외 2건")
        }

        @Test
        fun `조용한 시간에 걸린 공고는 알람마다 푸시를 미뤄 둔다`() {
            val user = user(10L)
            every { subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD) } returns
                listOf(Subscription(id = 1L, user = user, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"))

            service(now = LocalDateTime.of(2026, 12, 13, 6, 0))
                .notifyOnJobPostingsCreated(listOf(posting(1L, "병동 간호사"), posting(2L, "외래 간호사")))

            assertThat(savedAlarms).hasSize(2).allMatch(Alarm::pushPending)
            assertThat(sentPushes).isEmpty()
        }

        @Test
        fun `같은 공고에 회사 구독과 키워드 구독이 함께 걸리면 회사 사유로 알람 한 건`() {
            val user = user(10L)
            every { subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD) } returns
                listOf(Subscription(id = 1L, user = user, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"))
            every { subscriptionRepository.findAllByTypeAndCompanyIdIn(SubscriptionType.JOB_COMPANY, listOf(7L)) } returns
                listOf(Subscription(id = 2L, user = user, type = SubscriptionType.JOB_COMPANY, company = hospital))

            service().notifyOnJobPostingsCreated(listOf(posting(1L, "병동 간호사 채용")))

            val alarm = savedAlarms.single()
            assertThat(alarm.type).isEqualTo(AlarmType.JOB_SUBSCRIPTION_COMPANY)
            assertThat(alarm.subscriptionLabel).isEqualTo("한빛대학교병원")
            val push = sentPushes.single()
            assertThat(push.title).isEqualTo("구독한 곳의 새 채용공고 🔔")
            assertThat(push.body).isEqualTo("한빛대학교병원에서 새 채용공고를 올렸어요: 병동 간호사 채용")
        }

        @Test
        fun `키워드는 제목 말고도 회사명과 근무지역에서 찾고, 단어가 모두 있어야 한다`() {
            val regional = user(10L)
            val byCompany = user(11L)
            val unmatched = user(12L)
            every { subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD) } returns listOf(
                Subscription(id = 1L, user = regional, type = SubscriptionType.JOB_KEYWORD, keyword = "서울 간호사"),
                Subscription(id = 2L, user = byCompany, type = SubscriptionType.JOB_KEYWORD, keyword = "한빛 대학교병원"),
                Subscription(id = 3L, user = unmatched, type = SubscriptionType.JOB_KEYWORD, keyword = "부산 간호사"),
            )

            service().notifyOnJobPostingsCreated(listOf(posting(1L, "신규 채용", region = "서울특별시 강남구")))

            assertThat(savedAlarms.map { it.user.id }).containsExactlyInAnyOrder(10L, 11L)
        }

        @Test
        fun `이미 알린 (사용자, 공고) 는 건너뛴다`() {
            val user = user(10L)
            every { subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD) } returns
                listOf(Subscription(id = 1L, user = user, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"))
            every { alarmRepository.findUserJobPostingKeys(any(), any()) } returns listOf(UserJobPostingKey(10L, 1L))

            service().notifyOnJobPostingsCreated(listOf(posting(1L, "병동 간호사"), posting(2L, "외래 간호사")))

            assertThat(savedAlarms.map { it.jobPosting!!.id }).containsExactly(2L)
            assertThat(sentPushes.single().data).containsEntry("jobPostingId", "2")
        }

        @Test
        fun `걸린 공고가 없으면 아무것도 저장하거나 보내지 않는다`() {
            service().notifyOnJobPostingsCreated(listOf(posting(1L, "병동 간호사")))

            assertThat(savedAlarms).isEmpty()
            assertThat(sentPushes).isEmpty()
        }
    }

    private fun user(id: Long, push: Boolean? = true) =
        User(id = id, nickname = "구독자$id", alarmSettings = AlarmSettings(push = push))

    private fun setField(target: Any, name: String, value: Any?) {
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(target, value)
    }

    private companion object {
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    }
}
