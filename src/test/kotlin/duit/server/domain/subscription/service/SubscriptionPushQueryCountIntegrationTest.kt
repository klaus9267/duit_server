package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.JdbcCallCounter
import duit.server.support.JdbcCallCounterConfig
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import java.time.LocalDateTime

/**
 * 구독 알림의 SELECT 수는 구독자·알람 수와 상관없어야 한다.
 * 사용자의 관리자 정보(User.admin)와 행사의 조회수(Event.view)는 1:1 의 반대편이라 지연 로딩이 되지 않는다.
 * 함께 읽지 않으면 사용자·행사마다 SELECT 가 하나씩 더 나간다.
 * 알람 INSERT 는 건수만큼 나가므로 SELECT 만 센다.
 */
@Import(JdbcCallCounterConfig::class)
@DisplayName("구독 알림 SQL 수")
class SubscriptionPushQueryCountIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var notificationService: SubscriptionNotificationService

    @Autowired
    private lateinit var digestService: SubscriptionDigestService

    private var nextUser = 0

    @Test
    fun `행사 승인 알림의 SELECT 수는 구독자 수와 상관없다`() {
        assertThat(eventApprovalSelects(subscribers = 6)).isEqualTo(eventApprovalSelects(subscribers = 2))
    }

    @Test
    fun `채용공고 알림의 SELECT 수는 구독자 수와 상관없다`() {
        assertThat(jobPostingSelects(subscribers = 6)).isEqualTo(jobPostingSelects(subscribers = 2))
    }

    @Test
    fun `아침 푸시의 SELECT 수는 사용자·알람 수와 상관없다`() {
        assertThat(pendingPushSelects(users = 6)).isEqualTo(pendingPushSelects(users = 2))
    }

    private fun eventApprovalSelects(subscribers: Int): Int {
        val host = TestFixtures.host(name = "SQL 수 주최 $subscribers").also(entityManager::persist)
        val event = TestFixtures.event(title = "SQL 수 행사 $subscribers", host = host).also(entityManager::persist)
        repeat(subscribers) {
            entityManager.persist(Subscription(user = persistUser(), type = SubscriptionType.EVENT_HOST, host = host))
        }
        flushAndClear()
        val approved = entityManager.find(Event::class.java, event.id)

        JdbcCallCounter.reset()
        notificationService.notifyOnEventApproved(approved)
        return JdbcCallCounter.selectCount()
    }

    private fun jobPostingSelects(subscribers: Int): Int {
        val posting = TestFixtures.jobPosting(title = "SQL 수 공고 $subscribers", companyName = "SQL 수 병원 $subscribers")
            .also(entityManager::persist)
        repeat(subscribers) {
            entityManager.persist(Subscription(user = persistUser(), type = SubscriptionType.JOB_COMPANY, company = posting.company))
        }
        flushAndClear()
        val created = entityManager.createQuery(
            "SELECT p FROM JobPosting p JOIN FETCH p.company LEFT JOIN FETCH p.keywordList WHERE p.id = :id",
            JobPosting::class.java,
        ).setParameter("id", posting.id).singleResult

        JdbcCallCounter.reset()
        notificationService.notifyOnJobPostingsCreated(listOf(created))
        return JdbcCallCounter.selectCount()
    }

    private fun pendingPushSelects(users: Int): Int {
        val host = TestFixtures.host(name = "아침 푸시 주최 $users").also(entityManager::persist)
        val posting = TestFixtures.jobPosting(title = "아침 푸시 공고 $users", companyName = "아침 푸시 병원 $users")
            .also(entityManager::persist)
        repeat(users) { index ->
            val user = persistUser()
            // 사용자마다 다른 행사: 행사마다 조회수를 따로 읽는지 보기 위해서
            val event = TestFixtures.event(title = "아침 푸시 행사 $users-$index", host = host).also(entityManager::persist)
            entityManager.persist(Alarm(user = user, event = event, type = AlarmType.EVENT_SUBSCRIPTION_HOST, subscriptionLabel = host.name, pushPending = true))
            entityManager.persist(Alarm(user = user, jobPosting = posting, type = AlarmType.JOB_SUBSCRIPTION_KEYWORD, subscriptionLabel = "간호사", pushPending = true))
        }
        flushAndClear()

        JdbcCallCounter.reset()
        val pushes = digestService.sendPending(LocalDateTime.now())
        val selects = JdbcCallCounter.selectCount()
        assertThat(pushes).hasSize(users)
        return selects
    }

    private fun persistUser(): User {
        val key = nextUser++
        return TestFixtures.user(
            nickname = "SQL수$key",
            providerId = "query-count-$key",
            deviceToken = "query-count-token-$key",
            alarmSettings = AlarmSettings(push = true),
        ).also(entityManager::persist)
    }

    private fun flushAndClear() {
        entityManager.flush()
        entityManager.clear()
    }
}
