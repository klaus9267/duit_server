package duit.server.domain.subscription.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.RequiresDocker
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * blue-green 전환 중에는 서버 두 대가 함께 떠서 아침 푸시도 두 번 돈다.
 * 먼저 잠근 쪽이 보내고 표시를 지우는 동안 다른 쪽은 기다렸다가, 이미 보낸 알람을 건너뛰어야 한다.
 * 그동안 다른 서버의 공고 수집이 새 알람을 저장하는 것은 막지 않아야 한다 (READ COMMITTED 라 갭 잠금이 없다).
 *
 * 운영과 같은 InnoDB 잠금을 봐야 해서 MySQL 로 돌리고, 트랜잭션 경계를 보려고 테스트 트랜잭션 없이 돌린다.
 */
@RequiresDocker
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("미뤄 둔 구독 푸시 (MySQL) - 서버 두 대가 함께 돌 때")
class SubscriptionDigestMySqlTest : IntegrationTestSupport() {

    /** 첫 호출은 커밋 전에 [HOLD_MS] 동안 머물러, 먼저 잠근 서버가 아직 보내는 중인 때를 만든다 */
    @MockkBean
    private lateinit var pushSender: SubscriptionPushSender

    @Autowired
    private lateinit var digestService: SubscriptionDigestService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Test
    fun `먼저 잠근 쪽만 보내고, 다른 쪽은 기다렸다가 건너뛰며, 그동안 새 알람 저장은 막지 않는다`() {
        val now = LocalDateTime.now()
        val overnight = transactionTemplate.execute {
            val posting = persistPosting("밤사이")
            (1..3).map { index -> persistUser("overnight-$index").also { user -> repeat(2) { persistPendingAlarm(user, posting) } } }
        }!!

        val locked = CountDownLatch(1)
        val calls = AtomicInteger()
        every { pushSender.sendAfterCommit(any()) } answers {
            if (calls.getAndIncrement() == 0) {
                locked.countDown()
                Thread.sleep(HOLD_MS)
            }
        }
        val firstCommitted = AtomicBoolean(false)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val first = executor.submit<List<SubscriptionPush>> {
                digestService.sendPending(now).also { firstCommitted.set(true) }
            }
            check(locked.await(30, TimeUnit.SECONDS)) {
                "먼저 잠근 쪽이 푸시를 맡기지 않았다: ${runCatching { first.get(1, TimeUnit.SECONDS) }}"
            }

            // 다른 서버의 공고 수집: 먼저 잠근 쪽이 커밋하기 전에 저장을 마친다
            val newcomer = transactionTemplate.execute {
                persistUser("newcomer").also { persistPendingAlarm(it, persistPosting("막 들어온")) }
            }!!
            assertThat(firstCommitted).isFalse()

            // 다른 서버의 아침 푸시
            val second = digestService.sendPending(now)

            assertThat(first.get(30, TimeUnit.SECONDS).map { it.userId })
                .containsExactlyInAnyOrderElementsOf(overnight.map { it.id })
            assertThat(second.map { it.userId }).containsExactly(newcomer.id)

            // 방금 쓴 커넥션은 풀에 돌아가며 원래 격리 수준(MySQL 기본)으로 돌아온다
            val isolation = transactionTemplate.execute {
                entityManager.createNativeQuery("SELECT @@transaction_isolation").singleResult
            }
            assertThat(isolation).isEqualTo("REPEATABLE-READ")
        } finally {
            executor.shutdownNow()
        }
    }

    private fun persistPosting(key: String): JobPosting =
        TestFixtures.jobPosting(title = "$key 간호사", companyName = "MySQL $key 병원").also(entityManager::persist)

    private fun persistUser(key: String): User =
        TestFixtures.user(
            nickname = "아침$key",
            providerId = "morning-$key",
            deviceToken = "morning-token-$key",
            alarmSettings = AlarmSettings(push = true),
        ).also(entityManager::persist)

    private fun persistPendingAlarm(user: User, posting: JobPosting) {
        entityManager.persist(
            Alarm(user = user, jobPosting = posting, type = AlarmType.JOB_SUBSCRIPTION_KEYWORD, subscriptionLabel = "간호사", pushPending = true)
        )
    }

    companion object {
        private const val HOLD_MS = 1_500L

        @Container
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.0")

        @DynamicPropertySource
        @JvmStatic
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", mysql::getJdbcUrl)
            registry.add("spring.datasource.username", mysql::getUsername)
            registry.add("spring.datasource.password", mysql::getPassword)
            registry.add("spring.datasource.driver-class-name") { mysql.driverClassName }
            registry.add("spring.jpa.properties.hibernate.dialect") { "org.hibernate.dialect.MySQLDialect" }
        }
    }
}
