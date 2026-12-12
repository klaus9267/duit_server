package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("SubscriptionNotificationService 통합 테스트")
class SubscriptionNotificationServiceIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var notificationService: SubscriptionNotificationService

    @Autowired
    private lateinit var alarmRepository: AlarmRepository

    private val alarmSettings = AlarmSettings(push = true, bookmark = true, calendar = false, marketing = false)

    @Nested
    @DisplayName("notifyOnEventApproved - 행사 승인 알림")
    inner class EventNotificationTests {

        @Test
        @DisplayName("EVENT_HOST 구독자에게 EVENT_SUBSCRIPTION_HOST 알람이 생성된다")
        fun `EVENT_HOST 매칭 알람 생성`() {
            val host = TestFixtures.host(name = "구독 주최")
            entityManager.persist(host)

            val subscriber = TestFixtures.user(
                nickname = "구독자",
                providerId = "sub-1",
                deviceToken = "tok-sub-1",
                alarmSettings = alarmSettings,
            )
            entityManager.persist(subscriber)
            entityManager.persist(Subscription(user = subscriber, type = SubscriptionType.EVENT_HOST, host = host))

            val event = persistApprovedEvent(host = host, title = "테스트 행사")

            entityManager.flush()
            entityManager.clear()

            notificationService.notifyOnEventApproved(
                entityManager.find(Event::class.java, event.id!!)
            )
            entityManager.flush()
            entityManager.clear()

            val alarms = alarmRepository.findAll()
                .filter { it.user.id == subscriber.id }
            assertEquals(1, alarms.size)
            assertEquals(AlarmType.EVENT_SUBSCRIPTION_HOST, alarms[0].type)
            assertEquals(event.id, alarms[0].event!!.id)
        }

        @Test
        @DisplayName("알림 설정 네 칸이 모두 비어 있는 예전 사용자도 알림함에는 알람이 쌓인다 (푸시는 꺼짐으로 본다)")
        fun `알림 설정이 없는 사용자`() {
            val host = TestFixtures.host(name = "예전 사용자 주최").also(entityManager::persist)
            val legacy = TestFixtures.user(nickname = "예전사용자", providerId = "legacy-1", deviceToken = "tok-legacy-1", alarmSettings = null)
                .also(entityManager::persist)
            entityManager.persist(Subscription(user = legacy, type = SubscriptionType.EVENT_HOST, host = host))
            val event = persistApprovedEvent(host = host, title = "예전 사용자 행사")
            entityManager.flush()
            entityManager.clear()
            assertNull(entityManager.find(User::class.java, legacy.id!!).alarmSettings)
            entityManager.clear()

            notificationService.notifyOnEventApproved(entityManager.find(Event::class.java, event.id!!))
            entityManager.flush()
            entityManager.clear()

            val alarm = alarmRepository.findAll().single { it.user.id == legacy.id }
            assertEquals(AlarmType.EVENT_SUBSCRIPTION_HOST, alarm.type)
        }

        @Test
        @DisplayName("공동 주최 행사 — 두 번째 주최 구독자도 알람을 받고, 두 주최를 모두 구독한 사용자는 1개만 받는다")
        fun `EVENT_HOST 다중 주최 매칭`() {
            val firstHost = TestFixtures.host(name = "첫번째 주최")
            val secondHost = TestFixtures.host(name = "두번째 주최")
            entityManager.persist(firstHost)
            entityManager.persist(secondHost)

            val secondOnly = TestFixtures.user(nickname = "두번째구독자", providerId = "multi-1", deviceToken = "tok-multi-1", alarmSettings = alarmSettings)
            val both = TestFixtures.user(nickname = "둘다구독자", providerId = "multi-2", deviceToken = "tok-multi-2", alarmSettings = alarmSettings)
            entityManager.persist(secondOnly)
            entityManager.persist(both)
            entityManager.persist(Subscription(user = secondOnly, type = SubscriptionType.EVENT_HOST, host = secondHost))
            entityManager.persist(Subscription(user = both, type = SubscriptionType.EVENT_HOST, host = firstHost))
            entityManager.persist(Subscription(user = both, type = SubscriptionType.EVENT_HOST, host = secondHost))

            val event = persistApprovedEvent(hosts = listOf(firstHost, secondHost), title = "공동 주최 행사")

            entityManager.flush()
            entityManager.clear()

            notificationService.notifyOnEventApproved(
                entityManager.find(Event::class.java, event.id!!)
            )
            entityManager.flush()
            entityManager.clear()

            val alarmsByUser = alarmRepository.findAll()
                .filter { it.event?.id == event.id }
                .groupBy { it.user.id }
            assertEquals(1, alarmsByUser[secondOnly.id]?.size)
            assertEquals(1, alarmsByUser[both.id]?.size)
            assertEquals(AlarmType.EVENT_SUBSCRIPTION_HOST, alarmsByUser.getValue(secondOnly.id).single().type)
        }

        @Test
        @DisplayName("EVENT_KEYWORD 구독자 — 제목에 키워드 포함된 행사 매칭")
        fun `EVENT_KEYWORD 키워드 부분일치 매칭`() {
            val host = TestFixtures.host(name = "주최A")
            entityManager.persist(host)

            val matched = TestFixtures.user(nickname = "키워드유저", providerId = "kw-1", deviceToken = "tok-kw-1", alarmSettings = alarmSettings)
            val notMatched = TestFixtures.user(nickname = "다른키워드유저", providerId = "kw-2", deviceToken = "tok-kw-2", alarmSettings = alarmSettings)
            entityManager.persist(matched)
            entityManager.persist(notMatched)

            entityManager.persist(Subscription(user = matched, type = SubscriptionType.EVENT_KEYWORD, keyword = "AI"))
            entityManager.persist(Subscription(user = notMatched, type = SubscriptionType.EVENT_KEYWORD, keyword = "블록체인"))

            val event = persistApprovedEvent(host = host, title = "2026 AI 컨퍼런스")

            entityManager.flush()
            entityManager.clear()

            notificationService.notifyOnEventApproved(
                entityManager.find(Event::class.java, event.id!!)
            )
            entityManager.flush()
            entityManager.clear()

            val alarms = alarmRepository.findAll().filter { it.event?.id == event.id }
            assertEquals(1, alarms.size)
            assertEquals(matched.id, alarms[0].user.id)
            assertEquals(AlarmType.EVENT_SUBSCRIPTION_KEYWORD, alarms[0].type)
        }

        @Test
        @DisplayName("같은 행사로 두 번 호출해도 알람은 dedup 되어 1개")
        fun `중복 호출 dedup`() {
            val host = TestFixtures.host(name = "중복테스트주최")
            entityManager.persist(host)

            val user = TestFixtures.user(nickname = "dup-user", providerId = "dup-1", deviceToken = "tok-dup", alarmSettings = alarmSettings)
            entityManager.persist(user)
            entityManager.persist(Subscription(user = user, type = SubscriptionType.EVENT_HOST, host = host))

            val event = persistApprovedEvent(host = host, title = "중복 행사")

            entityManager.flush()
            entityManager.clear()

            val managedEvent = entityManager.find(Event::class.java, event.id!!)
            notificationService.notifyOnEventApproved(managedEvent)
            entityManager.flush()
            notificationService.notifyOnEventApproved(managedEvent)
            entityManager.flush()
            entityManager.clear()

            val alarms = alarmRepository.findAll().filter { it.user.id == user.id && it.event?.id == event.id }
            assertEquals(1, alarms.size)
        }
    }

    @Nested
    @DisplayName("notifyOnJobPostingsCreated - 채용공고 알림")
    inner class JobNotificationTests {

        @Test
        @DisplayName("JOB_KEYWORD 구독자 — 제목 부분일치 매칭")
        fun `JOB_KEYWORD 매칭 알람 생성`() {
            val user = TestFixtures.user(nickname = "잡유저", providerId = "job-1", deviceToken = "tok-job-1", alarmSettings = alarmSettings)
            entityManager.persist(user)
            entityManager.persist(Subscription(user = user, type = SubscriptionType.JOB_KEYWORD, keyword = "간호사"))

            val jobPosting = TestFixtures.jobPosting(title = "신규 간호사 채용")
            entityManager.persist(jobPosting)

            entityManager.flush()
            entityManager.clear()

            notificationService.notifyOnJobPostingsCreated(
                listOf(entityManager.find(JobPosting::class.java, jobPosting.id!!))
            )
            entityManager.flush()
            entityManager.clear()

            val alarms = alarmRepository.findAll().filter { it.jobPosting?.id == jobPosting.id }
            assertEquals(1, alarms.size)
            assertEquals(user.id, alarms[0].user.id)
            assertEquals(AlarmType.JOB_SUBSCRIPTION_KEYWORD, alarms[0].type)
            assertEquals("간호사", alarms[0].subscriptionLabel)
            assertTrue(alarms[0].event == null)
        }

        @Test
        @DisplayName("회사 구독과 키워드 구독이 함께 걸려도 사용자당 공고 하나에 알람 한 건 (회사 사유), 다시 불러도 늘지 않는다")
        fun `회사 사유 우선과 중복 방지`() {
            val user = TestFixtures.user(nickname = "회사구독자", providerId = "job-2", deviceToken = "tok-job-2", alarmSettings = alarmSettings)
            entityManager.persist(user)
            val first = TestFixtures.jobPosting(title = "병동 간호사 채용", companyName = "한빛대학교병원")
            val second = TestFixtures.jobPosting(title = "외래 간호사 채용", companyName = "다른병원")
            entityManager.persist(first)
            entityManager.persist(second)
            entityManager.persist(Subscription(user = user, type = SubscriptionType.JOB_COMPANY, company = first.company))
            entityManager.persist(Subscription(user = user, type = SubscriptionType.JOB_KEYWORD, keyword = "간호 사"))
            entityManager.flush()
            entityManager.clear()

            repeat(2) {
                notificationService.notifyOnJobPostingsCreated(
                    listOf(first.id!!, second.id!!).map { entityManager.find(JobPosting::class.java, it) }
                )
                entityManager.flush()
            }
            entityManager.clear()

            val alarms = alarmRepository.findAll().filter { it.user.id == user.id }.associateBy { it.jobPosting!!.id }
            assertEquals(2, alarms.size)
            assertEquals(AlarmType.JOB_SUBSCRIPTION_COMPANY, alarms.getValue(first.id).type)
            assertEquals("한빛대학교병원", alarms.getValue(first.id).subscriptionLabel)
            assertEquals(AlarmType.JOB_SUBSCRIPTION_KEYWORD, alarms.getValue(second.id).type)
        }
    }

    private fun persistApprovedEvent(host: Host? = null, title: String, hosts: List<Host> = listOfNotNull(host)): Event {
        val event = TestFixtures.event(
            hosts = hosts,
            title = title,
            startAt = LocalDateTime.now().plusDays(7),
            recruitmentStartAt = LocalDateTime.now().minusDays(1),
            recruitmentEndAt = LocalDateTime.now().plusDays(3),
            status = EventStatus.RECRUITING,
            statusGroup = EventStatusGroup.ACTIVE,
        )
        entityManager.persist(event)
        return event
    }
}
