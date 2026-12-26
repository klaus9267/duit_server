package duit.server.domain.deadline.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.host.entity.Host
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.support.IntegrationTestSupport
import duit.server.support.JdbcCallCounter
import duit.server.support.JdbcCallCounterConfig
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import java.time.LocalDate
import java.time.LocalDateTime

/** 마감 알림의 SELECT 수는 사용자·공고·알람 수와 상관없어야 한다. 쓰기는 알람 수만큼 나가므로 SELECT 만 센다 */
@Import(JdbcCallCounterConfig::class)
@DisplayName("마감 알림 SQL 수")
class DeadlineAlarmQueryCountIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var planner: DeadlineAlarmPlanner

    @Autowired
    private lateinit var writer: DeadlineAlarmWriter

    @Autowired
    private lateinit var changeNotificationService: PostingChangeNotificationService

    private val today = LocalDate.now()
    private lateinit var host: Host
    private var sequence = 0

    @BeforeEach
    fun setUp() {
        host = save(TestFixtures.host(name = "SQL 수 주최"))
    }

    private fun <T : Any> save(entity: T): T = entity.also(entityManager::persist)

    private fun user(): User {
        val key = "deadline-count-${sequence++}"
        return save(TestFixtures.user(nickname = key, providerId = key, deviceToken = key))
            .also { save(DeadlineFixtures.settings(it, daysBefore = setOf(7, 3, 1, 0))) }
    }

    /** 사용자마다 다른 공고 [each] 곳에 지원했고 [on] 에 서류 발표를 한다 */
    private fun applications(user: User, each: Int, on: LocalDate) = repeat(each) {
        val posting = save(TestFixtures.jobPosting(expiresAt = on.minusDays(9).atStartOfDay(), isActive = false))
        save(DeadlineFixtures.application(user, posting, JobApplicationDetail(appliedOn = on.minusDays(10), documentResultOn = on)))
    }

    /** 사용자마다 다른 행사·채용공고·봉사 카드를 [each] 개씩, 접수를 시작하는 것과 두 출처에 올라온 것도 하나씩 북마크한다 */
    private fun bookmarks(user: User, each: Int, closesOn: LocalDate) = repeat(each) {
        val organization = save(DeadlineFixtures.organization())
        save(TestFixtures.bookmark(user, save(DeadlineFixtures.openEvent(host, recruitmentEndAt = closesOn.atTime(18, 0)))))
        save(TestFixtures.bookmark(user, save(DeadlineFixtures.openEvent(host, recruitmentStartAt = closesOn.atTime(10, 0)))))
        val posting = save(TestFixtures.jobPosting(expiresAt = closesOn.atStartOfDay()))
        val copy = save(TestFixtures.hospitalJobPosting(expiresAt = closesOn.atStartOfDay(), duplicateOfId = posting.id))
        listOf(posting, copy).forEach { save(TestFixtures.jobBookmark(user, it)) }
        save(VolunteerBookmark(user = user, program = save(DeadlineFixtures.program(organization, recruitEndDate = closesOn))))
    }

    private fun selects(block: () -> Unit): Int {
        entityManager.flush()
        entityManager.clear()
        JdbcCallCounter.reset()
        block()
        entityManager.flush()
        return JdbcCallCounter.selectCount()
    }

    private fun sendSlot(date: LocalDate, expected: Int) {
        val slotAt = date.atTime(9, 0)
        val plan = planner.planSlot(slotAt, slotAt)
        writer.raise(plan.drafts, slotAt)
        assertThat(plan.drafts).hasSize(expected)
    }

    @Test
    fun `회차의 SELECT 수는 사용자·공고 수와 상관없다`() {
        // 북마크한 뒤에 열리는 공고만 접수 시작을 알리므로 앞날로 잡는다. 두 날이 멀어 서로의 데이터는 잡히지 않는다
        fun slotSelects(date: LocalDate, users: Int, each: Int): Int {
            repeat(users) {
                val user = user()
                bookmarks(user, each, closesOn = date)
                applications(user, each, on = date)
            }
            return selects { sendSlot(date, expected = users * each * 5) }
        }

        assertThat(slotSelects(today.plusDays(60), users = 5, each = 3)).isEqualTo(slotSelects(today.plusDays(30), users = 1, each = 1))
    }

    @Test
    fun `있던 알람을 다시 올리는 회차의 SELECT 수도 알람 수와 상관없다`() {
        fun againSelects(closesOn: LocalDate, users: Int, each: Int): Int {
            repeat(users) { bookmarks(user(), each, closesOn) }
            sendSlot(closesOn.minusDays(3), expected = users * each * 3)
            entityManager.flush()
            // 알람을 만든 때는 저장할 때 지금으로 정해진다. 사흘 전에 올린 것으로 돌려놓는다
            entityManager.createQuery("UPDATE Alarm a SET a.createdAt = :raisedAt WHERE a.createdAt >= :today")
                .setParameter("raisedAt", closesOn.minusDays(3).atTime(9, 0)).setParameter("today", today.atStartOfDay()).executeUpdate()
            return selects { sendSlot(closesOn.minusDays(1), expected = users * each * 3) }
        }

        assertThat(againSelects(today.minusDays(30), users = 5, each = 3)).isEqualTo(againSelects(today.minusDays(60), users = 1, each = 1))
    }

    @Test
    fun `다음에 올 알림의 SELECT 수는 북마크하거나 지원한 공고 수와 상관없다`() {
        fun upcomingSelects(each: Int): Int {
            val user = user()
            bookmarks(user, each, closesOn = today.plusDays(10))
            applications(user, each, on = today.plusDays(1))
            return selects { assertThat(planner.findUpcoming(user.id!!, LocalDateTime.now(), size = 20)).hasSizeGreaterThan(each) }
        }

        assertThat(upcomingSelects(each = 5)).isEqualTo(upcomingSelects(each = 1))
    }

    @Test
    fun `바뀐 공고 알림의 SELECT 수는 공고·사용자 수와 상관없다`() {
        fun changeSelects(users: Int, postings: Int): Int {
            val changed = List(postings) { save(TestFixtures.jobPosting(companyName = "SQL 수 병원 ${sequence++}")) }
            val receivers = List(users) { user() }
            receivers.forEach { user -> changed.forEach { save(TestFixtures.jobBookmark(user, it)) } }
            // 절반은 전에도 바뀌어 있던 알람을 다시 올린다
            changed.filterIndexed { index, _ -> index % 2 == 0 }.forEach { posting ->
                receivers.forEach { save(Alarm(user = it, jobPosting = posting, type = AlarmType.JOB_CHANGED, title = "지난 변경")) }
            }
            return selects { changeNotificationService.notifyJobPostingsChanged(changed.map(::requirementsChange)) }
        }

        assertThat(changeSelects(users = 5, postings = 6)).isEqualTo(changeSelects(users = 1, postings = 2))
    }

    private fun requirementsChange(posting: JobPosting) = JobPostingChange(posting.id!!, deadline = null, requirementsChanged = true)
}
