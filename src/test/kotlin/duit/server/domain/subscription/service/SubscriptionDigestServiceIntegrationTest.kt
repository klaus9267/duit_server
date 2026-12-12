package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("SubscriptionDigestService - 밤사이 쌓인 구독 알림 아침 묶음")
class SubscriptionDigestServiceIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var digestService: SubscriptionDigestService

    private lateinit var event: Event
    private lateinit var jobs: List<JobPosting>

    @BeforeEach
    fun setUp() {
        val host = TestFixtures.host(name = "묶음 주최").also(entityManager::persist)
        event = TestFixtures.event(title = "밤사이 행사", host = host).also(entityManager::persist)
        jobs = listOf("병동 간호사", "외래 간호사").map { title ->
            TestFixtures.jobPosting(title = title, companyName = "한빛병원").also(entityManager::persist)
        }
    }

    @Test
    fun `사용자당 한 건 - 여러 건이면 묶고, 한 건이면 그 알림 그대로 보낸다`() {
        val many = persistUser("many")
        val one = persistUser("one")
        alarm(many, jobPosting = jobs[0], label = "간호사")
        alarm(many, jobPosting = jobs[1], label = "간호사")
        alarm(many, event = event, type = AlarmType.EVENT_SUBSCRIPTION_HOST, label = "묶음 주최")
        val single = alarm(one, jobPosting = jobs[0], type = AlarmType.JOB_SUBSCRIPTION_COMPANY, label = "한빛병원")
        flushAndClear()

        val pushes = digestService.sendDigest(LocalDateTime.now().minusHours(1), LocalDateTime.now().plusHours(1))
            .associateBy { it.userId }

        assertThat(pushes).hasSize(2)
        with(pushes.getValue(many.id!!)) {
            assertThat(title).isEqualTo("밤사이 새 맞춤 알림 3건 🔔")
            assertThat(data).containsEntry("type", SubscriptionPushComposer.DIGEST_TYPE)
                .containsEntry("count", "3")
                .containsEntry("tab", "all")
        }
        with(pushes.getValue(one.id!!)) {
            assertThat(body).isEqualTo("한빛병원에서 새 채용공고를 올렸어요: 병동 간호사")
            assertThat(data).containsEntry("type", "job_subscription_company")
                .containsEntry("jobPostingId", jobs[0].id.toString())
                .containsEntry("alarmId", single.id.toString())
        }
    }

    @Test
    fun `그 사이 읽은 알림, 푸시를 끈 사용자, 알림 설정이 없는 예전 사용자, 범위 밖 알림, 북마크 알림은 보내지 않는다`() {
        val reader = persistUser("reader")
        val pushOff = persistUser("push-off", push = false)
        val unset = TestFixtures.user(nickname = "묶음unset", providerId = "digest-unset", deviceToken = "digest-token-unset", alarmSettings = null)
            .also(entityManager::persist)
        alarm(reader, jobPosting = jobs[0], label = "간호사", isRead = true)
        alarm(reader, event = event, type = AlarmType.EVENT_START)
        alarm(pushOff, jobPosting = jobs[1], label = "간호사")
        alarm(unset, jobPosting = jobs[0], label = "간호사")
        flushAndClear()

        assertThat(digestService.sendDigest(LocalDateTime.now().minusHours(1), LocalDateTime.now().plusHours(1))).isEmpty()
        assertThat(digestService.sendDigest(LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1))).isEmpty()
    }

    private fun persistUser(key: String, push: Boolean = true): User =
        TestFixtures.user(
            nickname = "묶음$key",
            providerId = "digest-$key",
            deviceToken = "digest-token-$key",
            alarmSettings = AlarmSettings(push = push),
        ).also(entityManager::persist)

    private fun alarm(
        user: User,
        event: Event? = null,
        jobPosting: JobPosting? = null,
        type: AlarmType = AlarmType.JOB_SUBSCRIPTION_KEYWORD,
        label: String? = null,
        isRead: Boolean = false,
    ): Alarm = Alarm(user = user, event = event, jobPosting = jobPosting, type = type, isRead = isRead, subscriptionLabel = label)
        .also(entityManager::persist)

    private fun flushAndClear() {
        entityManager.flush()
        entityManager.clear()
    }
}
