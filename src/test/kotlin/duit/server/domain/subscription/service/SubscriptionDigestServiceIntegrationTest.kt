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

@DisplayName("SubscriptionDigestService - 조용한 시간에 미뤄 둔 구독 푸시")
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
    fun `사용자당 한 건 - 여러 건이면 최신 알림을 대표로 묶고, 한 건이면 그 알림 그대로 보낸다`() {
        val many = persistUser("many")
        val one = persistUser("one")
        alarm(many, jobPosting = jobs[0], label = "간호사")
        alarm(many, jobPosting = jobs[1], label = "간호사")
        alarm(many, event = event, type = AlarmType.EVENT_SUBSCRIPTION_HOST, label = "묶음 주최")
        val single = alarm(one, jobPosting = jobs[0], type = AlarmType.JOB_SUBSCRIPTION_COMPANY, label = "한빛병원")
        flushAndClear()

        val pushes = digestService.sendPending(LocalDateTime.now()).associateBy { it.userId }

        assertThat(pushes).hasSize(2)
        with(pushes.getValue(many.id!!)) {
            assertThat(title).isEqualTo("밤사이 새 맞춤 알림 3건 🔔")
            assertThat(body).isEqualTo("밤사이 행사 외 2건")
            assertThat(data).containsEntry("type", SubscriptionPushComposer.DIGEST_TYPE)
                .containsEntry("count", "3")
                .containsEntry("tab", "all")
        }
        with(pushes.getValue(one.id!!)) {
            assertThat(body).isEqualTo("한빛병원에서 새 채용공고를 올렸어요: 병동 간호사")
            assertThat(data).containsEntry("type", "job_subscription_company")
                .containsEntry("jobPostingId", jobs[0].id.toString())
                .containsEntry("alarmId", single.id.toString())
                .doesNotContainKey("subscriptionId")
        }
    }

    @Test
    fun `바뀐 공고와 글 알림이 섞이면 새 맞춤 알림이라 하지 않고, 한 건이면 남긴 글을 그대로 보낸다`() {
        val mixed = persistUser("mixed")
        val one = persistUser("message")
        alarm(mixed, jobPosting = jobs[0], label = "간호사")
        alarm(mixed, event = event, type = AlarmType.EVENT_CHANGED, title = "모집 마감일이 바뀌었어요", body = "12월 30일 → 1월 6일")
        alarm(mixed, type = AlarmType.JOB_RECRUITMENT_END, title = "새 공지가 올라왔어요", body = "눌러서 확인해 보세요", link = "/notices/7")
        val message = alarm(one, type = AlarmType.JOB_RECRUITMENT_END, title = "새 공지가 올라왔어요", body = "눌러서 확인해 보세요", link = "/notices/7")
        flushAndClear()

        val pushes = digestService.sendPending(LocalDateTime.now()).associateBy { it.userId }

        with(pushes.getValue(mixed.id!!)) {
            assertThat(title).isEqualTo("밤사이 알림 3건")
            assertThat(body).isEqualTo("새 공지가 올라왔어요 외 2건")
            assertThat(data).isEqualTo(mapOf("type" to SubscriptionPushComposer.DIGEST_TYPE, "count" to "3", "tab" to "all"))
        }
        with(pushes.getValue(one.id!!)) {
            assertThat(title).isEqualTo("새 공지가 올라왔어요")
            assertThat(body).isEqualTo("눌러서 확인해 보세요")
            assertThat(data).isEqualTo(mapOf("type" to "job_recruitment_end", "link" to "/notices/7", "alarmId" to message.id.toString()))
        }
    }

    @Test
    fun `보낸 알림은 표시를 지워 다음 실행에서 다시 보내지 않는다`() {
        val user = persistUser("once")
        alarm(user, jobPosting = jobs[0], label = "간호사")
        alarm(user, jobPosting = jobs[1], label = "간호사")
        flushAndClear()

        assertThat(digestService.sendPending(LocalDateTime.now())).hasSize(1)

        assertThat(pendingAlarmCount()).isZero()
        assertThat(digestService.sendPending(LocalDateTime.now())).isEmpty()
    }

    @Test
    fun `미뤄 두지 않은 알림, 그 사이 읽은 알림, 푸시를 끈 사용자, 알림 설정이 없는 예전 사용자는 보내지 않고 표시만 지운다`() {
        val reader = persistUser("reader")
        val pushOff = persistUser("push-off", settings = AlarmSettings(push = false))
        val unset = persistUser("unset", settings = null)
        alarm(reader, jobPosting = jobs[0], label = "간호사", isRead = true)
        alarm(reader, jobPosting = jobs[1], label = "간호사", pending = false)
        alarm(reader, event = event, type = AlarmType.EVENT_START, pending = false)
        alarm(pushOff, jobPosting = jobs[1], label = "간호사")
        alarm(unset, jobPosting = jobs[0], label = "간호사")
        flushAndClear()

        assertThat(digestService.sendPending(LocalDateTime.now())).isEmpty()

        assertThat(pendingAlarmCount()).isZero()
    }

    @Test
    fun `하루가 지나도록 보내지 못한 알림은 알림함에만 둔다`() {
        val user = persistUser("stale")
        alarm(user, jobPosting = jobs[0], label = "간호사")
        flushAndClear()

        assertThat(digestService.sendPending(LocalDateTime.now().plus(SubscriptionDigestService.PENDING_PUSH_LIFETIME).plusMinutes(1)))
            .isEmpty()

        assertThat(pendingAlarmCount()).isZero()
    }

    private fun persistUser(key: String, settings: AlarmSettings? = AlarmSettings(push = true)): User =
        TestFixtures.user(
            nickname = "묶음$key",
            providerId = "digest-$key",
            deviceToken = "digest-token-$key",
            alarmSettings = settings,
        ).also(entityManager::persist)

    private fun alarm(
        user: User,
        event: Event? = null,
        jobPosting: JobPosting? = null,
        type: AlarmType = AlarmType.JOB_SUBSCRIPTION_KEYWORD,
        label: String? = null,
        isRead: Boolean = false,
        pending: Boolean = true,
        title: String? = null,
        body: String? = null,
        link: String? = null,
    ): Alarm = Alarm(
        user = user,
        event = event,
        jobPosting = jobPosting,
        type = type,
        isRead = isRead,
        subscriptionLabel = label,
        title = title,
        body = body,
        link = link,
        pushPending = pending,
    ).also(entityManager::persist)

    private fun pendingAlarmCount(): Long =
        entityManager.createQuery("SELECT COUNT(a) FROM Alarm a WHERE a.pushPending = true", Long::class.javaObjectType)
            .singleResult

    private fun flushAndClear() {
        entityManager.flush()
        entityManager.clear()
    }
}
