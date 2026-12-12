package duit.server.domain.subscription.service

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

/**
 * 구독 알림의 SELECT 수는 구독자 수와 상관없어야 한다.
 * 사용자의 관리자 정보(User.admin)는 1:1 의 반대편이라 지연 로딩이 되지 않는다.
 * 함께 읽지 않으면 구독자마다 SELECT 가 하나씩 더 나간다.
 * 알람 INSERT 는 건수만큼 나가므로 SELECT 만 센다.
 */
@Import(JdbcCallCounterConfig::class)
@DisplayName("구독 알림 SQL 수")
class SubscriptionPushQueryCountIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var notificationService: SubscriptionNotificationService

    private var nextUser = 0

    @Test
    fun `행사 승인 알림의 SELECT 수는 구독자 수와 상관없다`() {
        assertThat(eventApprovalSelects(subscribers = 6)).isEqualTo(eventApprovalSelects(subscribers = 2))
    }

    @Test
    fun `채용공고 알림의 SELECT 수는 구독자 수와 상관없다`() {
        assertThat(jobPostingSelects(subscribers = 6)).isEqualTo(jobPostingSelects(subscribers = 2))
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
