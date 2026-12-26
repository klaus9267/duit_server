package duit.server.domain.deadline.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.service.AlarmDelivery
import duit.server.domain.deadline.entity.DeadlineAlarmRun
import duit.server.domain.deadline.repository.DeadlineAlarmRunRepository
import duit.server.domain.deadline.support.CommittedDeadlineData
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 회차를 처음부터 끝까지. 묶음마다 커밋하므로 테스트 트랜잭션 없이 돌리고, 만든 행은 직접 지운다.
 * 알람을 만든 때는 저장할 때 지금으로 정해지므로 첫 회차의 날은 오늘이어야 한다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("DeadlineAlarmService - 회차 발송 (실제 커밋)")
class DeadlineAlarmServiceIntegrationTest : IntegrationTestSupport() {

    @MockkBean
    private lateinit var pushSender: SubscriptionPushSender

    @Autowired
    private lateinit var service: DeadlineAlarmService

    @Autowired
    private lateinit var planner: DeadlineAlarmPlanner

    @Autowired
    private lateinit var alarmRepository: AlarmRepository

    @Autowired
    private lateinit var runRepository: DeadlineAlarmRunRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private lateinit var data: CommittedDeadlineData
    private val pushes = mutableListOf<SubscriptionPush>()
    private val today = LocalDate.now()

    @BeforeEach
    fun setUp() {
        data = CommittedDeadlineData(entityManager, transactionTemplate)
        pushes.clear()
        every { pushSender.sendAfterCommit(any()) } answers { pushes += firstArg<List<SubscriptionPush>>() }
    }

    @AfterEach
    fun tearDown() = data.deleteAll()

    private fun runAt(at: LocalDateTime) = service.sendDueSlots(DeadlineFixtures.clockAt(at))

    private fun eventClosing(at: LocalDateTime, title: String = "중환자간호 실무 세미나") =
        data.save(DeadlineFixtures.openEvent(data.host, title = title, recruitmentEndAt = at))

    private fun jobClosing(on: LocalDate, companyName: String = "가람대학교병원") =
        data.save(TestFixtures.jobPosting(title = "신규간호사 채용", companyName = companyName, expiresAt = on.atStartOfDay()))

    private fun alarmsOf(user: User): List<Alarm> = data.inTransaction { alarmRepository.findAll().filter { it.user.id == user.id } }

    private fun forgetRuns() = data.inTransaction { runRepository.deleteAll() }

    private fun dateText(date: LocalDate) = "${date.monthValue}월 ${date.dayOfMonth}일"

    @Test
    fun `한 건이면 그 공고를 여는 푸시를 보내고 알림함에 같은 글을 남긴다`() {
        val nurse = data.user()
        val posting = jobClosing(today.plusDays(3)).also { data.bookmark(nurse, it) }

        runAt(today.atTime(9, 0))

        val alarm = alarmsOf(nurse).single()
        assertThat(alarm.type).isEqualTo(AlarmType.JOB_RECRUITMENT_END)
        assertThat(alarm.title).isEqualTo("가람대학교병원 채용 마감 3일 전")
        assertThat(alarm.body).isEqualTo("신규간호사 채용 · ${dateText(today.plusDays(3))}까지")
        assertThat(alarm.isRead).isFalse()
        assertThat(alarm.pushPending).isFalse()
        assertThat(pushes).containsExactly(
            SubscriptionPush(
                userId = nurse.id!!,
                title = alarm.title!!,
                body = alarm.body!!,
                data = mapOf("type" to "job_recruitment_end", "jobPostingId" to posting.id.toString(), "alarmId" to alarm.id.toString()),
            )
        )
    }

    @Test
    fun `행사·채용공고·봉사를 푸시 한 건으로 묶고 가장 급한 것을 대표로 한다`() {
        val nurse = data.user()
        data.bookmark(nurse, eventClosing(today.plusDays(3).atTime(18, 0)))
        data.bookmark(nurse, jobClosing(today.plusDays(1)))
        data.bookmark(nurse, data.save(DeadlineFixtures.program(data.organization, recruitEndDate = today.plusDays(3))))

        runAt(today.atTime(9, 0))

        assertThat(alarmsOf(nurse).map { it.type }).containsExactlyInAnyOrder(
            AlarmType.RECRUITMENT_END, AlarmType.JOB_RECRUITMENT_END, AlarmType.VOLUNTEER_RECRUITMENT_END,
        )
        assertThat(pushes).containsExactly(
            SubscriptionPush(
                userId = nurse.id!!,
                title = "다가오는 마감 3건",
                body = "가람대학교병원 하루 전 외 2건",
                data = mapOf("type" to "subscription_digest", "count" to "3", "tab" to "all"),
            )
        )
    }

    @Test
    fun `지원한 곳은 북마크와 묶지 않고 곳마다, 폰이 글을 더할 수 있게 보낸다`() {
        val nurse = data.user()
        data.bookmark(nurse, jobClosing(today.plusDays(1)))
        data.bookmark(nurse, jobClosing(today.plusDays(3)))
        val applied = listOf("나래병원", "다온병원").map { jobClosing(today.minusDays(5), companyName = it) }
        applied.forEach { data.application(nurse, it, JobApplicationDetail(appliedOn = today.minusDays(9), documentResultOn = today)) }

        runAt(today.atTime(9, 0))

        val alarms = alarmsOf(nurse).filter { it.type == AlarmType.JOB_DOCUMENT_RESULT }
        assertThat(alarms.map { it.title }).containsExactlyInAnyOrder("나래병원 서류 발표 날", "다온병원 서류 발표 날")
        assertThat(alarms.map { it.body }).containsOnly("${dateText(today)} · 신규간호사 채용")
        assertThat(alarms.map { it.link }).containsExactlyInAnyOrderElementsOf(applied.map { "/job-applications/${it.id}" })

        val (completed, others) = pushes.partition { it.completedByApp }
        assertThat(others.map { it.title }).containsExactly("다가오는 마감 2건")
        assertThat(completed).containsExactlyInAnyOrderElementsOf(
            alarms.map {
                SubscriptionPush(
                    userId = nurse.id!!,
                    title = it.title!!,
                    body = it.body!!,
                    data = mapOf(
                        "type" to "job_document_result",
                        "jobPostingId" to it.link!!.substringAfterLast('/'),
                        "link" to it.link!!,
                        "alarmId" to it.id.toString(),
                    ),
                    completedByApp = true,
                )
            }
        )
    }

    @Test
    fun `면접 날이 바뀌면 있던 알람을 새 날짜로 다시 올린다`() {
        val nurse = data.user()
        val posting = jobClosing(today.minusDays(5), companyName = "나래병원")
        val application = data.application(nurse, posting, JobApplicationDetail(appliedOn = today.minusDays(9), interviewOn = today.plusDays(1)))
        runAt(today.atTime(20, 0))
        val first = alarmsOf(nurse).single()

        val postponed = today.plusDays(8)
        data.inTransaction { entityManager.merge(application.apply { detail = detail.copy(interviewOn = postponed) }) }
        runAt(postponed.minusDays(1).atTime(20, 0))

        val again = alarmsOf(nurse).single()
        assertThat(again.id).isEqualTo(first.id)
        assertThat(first.body).startsWith(dateText(today.plusDays(1)))
        assertThat(again.title).isEqualTo("나래병원 내일 면접")
        assertThat(again.body).startsWith(dateText(postponed))
        assertThat(pushes).hasSize(2)
    }

    @Test
    fun `봉사 카드에 이어진 행사가 있으면 행사 ID 도 싣는다`() {
        val nurse = data.user()
        val event = eventClosing(today.plusDays(3).atTime(18, 0))
        val card = data.save(DeadlineFixtures.program(data.organization, recruitEndDate = today.plusDays(3), event = event))
        data.bookmark(nurse, card)

        runAt(today.atTime(9, 0))

        assertThat(pushes.single().data).containsAllEntriesOf(
            mapOf("type" to "volunteer_recruitment_end", "volunteerProgramId" to card.id.toString(), "eventId" to event.id.toString())
        )
        assertThat(alarmsOf(nurse).single().body).endsWith("${dateText(today.plusDays(3))} 18시까지")
    }

    @Test
    fun `같은 회차를 두 번 돌려도 한 번만 보낸다`() {
        val nurse = data.user()
        data.bookmark(nurse, jobClosing(today.plusDays(3)))

        runAt(today.atTime(9, 0))
        runAt(today.atTime(9, 5))
        assertThat(pushes).hasSize(1)

        // 끝냈다고 적기 전에 서버가 죽은 경우: 회차를 다시 해도 이미 올린 사람에게는 보내지 않는다
        forgetRuns()
        val late = data.user()
        data.bookmark(late, jobClosing(today.plusDays(1), companyName = "나래병원"))
        runAt(today.atTime(9, 10))

        assertThat(pushes.map { it.userId }).containsExactly(nurse.id, late.id)
        assertThat(alarmsOf(nurse)).hasSize(1)
        assertThat(runs()).containsExactly(today.atTime(9, 0) to 2)
    }

    @Test
    fun `낮에 받는 시각을 바꿔도 같은 알림이 하루에 두 번 가지 않는다`() {
        val nurse = data.user()
        data.bookmark(nurse, jobClosing(today.plusDays(3)))
        runAt(today.atTime(9, 0))

        data.settings(nurse) { DeadlineFixtures.settings(it, hour = 12) }
        runAt(today.atTime(12, 0))

        assertThat(pushes).hasSize(1)
        assertThat(runs()).containsExactlyInAnyOrder(today.atTime(9, 0) to 1, today.atTime(12, 0) to 1)
    }

    @Test
    fun `3일 전에 올린 알람을 하루 전에 같은 행으로 다시 올린다`() {
        val nurse = data.user()
        val event = eventClosing(today.plusDays(3).atTime(18, 0)).also { data.bookmark(nurse, it) }
        val posting = jobClosing(today.plusDays(3)).also { data.bookmark(nurse, it) }
        runAt(today.atTime(9, 0))
        val first = alarmsOf(nurse)
        data.inTransaction { first.forEach { alarmRepository.findById(it.id!!).get().isRead = true } }

        val dayBefore = today.plusDays(2).atTime(9, 0)
        runAt(dayBefore)

        val again = alarmsOf(nurse)
        assertThat(again.map { it.id }).containsExactlyInAnyOrderElementsOf(first.map { it.id })
        assertThat(again).allSatisfy {
            assertThat(it.isRead).isFalse()
            assertThat(it.createdAt.truncatedTo(ChronoUnit.SECONDS)).isEqualTo(dayBefore)
        }
        assertThat(again.map { it.title }).containsExactlyInAnyOrder("중환자간호 실무 세미나 마감 하루 전", "가람대학교병원 채용 마감 하루 전")
        assertThat(pushes.map { it.title }).containsExactly("다가오는 마감 2건", "다가오는 마감 2건")
        assertThat(listOf(event.id, posting.id)).doesNotContainNull()
    }

    @Test
    fun `9시에 돌지 못하고 11시에 켜져도 그날 안에 보내고, 21시부터는 보내지 않는다`() {
        val nurse = data.user()
        data.bookmark(nurse, jobClosing(today.plusDays(3)))

        runAt(today.atTime(8, 59))
        runAt(today.atTime(21, 0))
        assertThat(pushes).isEmpty()
        assertThat(runs()).isEmpty()

        runAt(today.atTime(11, 0))
        assertThat(pushes).hasSize(1)
        assertThat(runs()).containsExactly(today.atTime(9, 0) to 1)
    }

    @Test
    fun `한 묶음을 보내는 사이 밤이 되어도 아침으로 미루지 않는다`() {
        val nurse = data.user().also { user -> data.settings(user) { DeadlineFixtures.settings(it, daysBefore = setOf(0), hour = 20) } }
        data.bookmark(nurse, jobClosing(today))
        val night = PushQuietHours(enabled = true, clock = DeadlineFixtures.clockAt(today.atTime(21, 0)))
        val writer = DeadlineAlarmWriter(alarmRepository, AlarmDelivery(alarmRepository, pushSender, night), runRepository, entityManager)
        val evening = today.atTime(20, 0)

        data.inTransaction { writer.raise(planner.planSlot(evening, evening).drafts, evening) }

        assertThat(alarmsOf(nurse).single().pushPending).isFalse()
        assertThat(pushes.single().title).isEqualTo("가람대학교병원 채용 오늘 마감")
    }

    @Test
    fun `도중에 실패하면 나머지는 보내고, 다음 실행에서 남은 사람에게만 보낸다`() {
        val posting = jobClosing(today.plusDays(3))
        val nurses = data.inTransaction {
            (1..501).map { TestFixtures.user(nickname = "묶음$it", providerId = "chunk-${System.nanoTime()}-$it").also(entityManager::persist) }
                .onEach { entityManager.persist(TestFixtures.jobBookmark(it, posting)) }
        }
        var calls = 0
        every { pushSender.sendAfterCommit(any()) } answers {
            // 알람을 저장한 뒤 실패해도 그 묶음은 통째로 되돌아간다
            if (calls++ == 0) throw IllegalStateException("연결이 끊김")
            pushes += firstArg<List<SubscriptionPush>>()
        }

        try {
            runAt(today.atTime(9, 0))
            assertThat(pushes.size).isLessThan(501)
            assertThat(raisedCount(posting.id!!)).isEqualTo(pushes.size.toLong())
            assertThat(runs()).isEmpty()

            runAt(today.atTime(9, 5))
            assertThat(pushes.map { it.userId }).containsExactlyInAnyOrderElementsOf(nurses.map { it.id })
            assertThat(raisedCount(posting.id!!)).isEqualTo(501)
            assertThat(runs()).containsExactly(today.atTime(9, 0) to 501)
        } finally {
            data.inTransaction {
                val ids = nurses.map { it.id }
                listOf("Alarm e WHERE e.user.id IN :ids", "JobBookmark b WHERE b.user.id IN :ids", "User u WHERE u.id IN :ids")
                    .forEach { entityManager.createQuery("DELETE FROM $it").setParameter("ids", ids).executeUpdate() }
            }
        }
    }

    @Test
    fun `한 달 지난 회차 기록은 지운다`() {
        val old = today.minusDays(31).atTime(9, 0)
        val recent = today.minusDays(29).atTime(9, 0)
        data.inTransaction { listOf(old, recent).forEach { runRepository.save(DeadlineAlarmRun(it, it, 0)) } }

        runAt(today.atTime(9, 0))

        assertThat(runs().map { it.first }).containsExactlyInAnyOrder(recent, today.atTime(9, 0))
    }

    private fun runs(): List<Pair<LocalDateTime, Int>> = data.inTransaction { runRepository.findAll().map { it.slotAt to it.alarmCount } }

    private fun raisedCount(jobPostingId: Long): Long = data.inTransaction {
        entityManager.createQuery("SELECT COUNT(a) FROM Alarm a WHERE a.jobPosting.id = :id", Long::class.javaObjectType)
            .setParameter("id", jobPostingId).singleResult
    }
}
