package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.jobapplication.entity.JobApplicationId
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("DeadlineAlarmPlanner - 회차에 보낼 것과 다음에 올 알림")
class DeadlineAlarmPlannerIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var planner: DeadlineAlarmPlanner

    private val today = LocalDate.now()
    private val allDays = setOf(7, 3, 1, 0)

    private var sequence = 0

    private fun <T : Any> persist(entity: T): T = entity.also(entityManager::persist)

    private fun user(settings: AlarmSettings? = AlarmSettings(), hasDevice: Boolean = true): User {
        val key = "planner-${sequence++}"
        return persist(TestFixtures.user(nickname = key, providerId = key, alarmSettings = settings, deviceToken = "token-$key".takeIf { hasDevice }))
    }

    private val host by lazy { persist(TestFixtures.host(name = "가람간호학회")) }

    private fun eventClosing(at: LocalDateTime): Event = event(recruitmentEndAt = at)

    private fun event(
        recruitmentStartAt: LocalDateTime? = null,
        recruitmentEndAt: LocalDateTime? = null,
        startAt: LocalDateTime? = LocalDateTime.now().plusDays(40),
        status: EventStatus = EventStatus.RECRUITING,
        statusGroup: EventStatusGroup = EventStatusGroup.ACTIVE,
    ): Event = persist(
        DeadlineFixtures.openEvent(
            host,
            recruitmentStartAt = recruitmentStartAt,
            recruitmentEndAt = recruitmentEndAt,
            startAt = startAt,
            status = status,
            statusGroup = statusGroup,
        )
    )

    private fun jobClosing(on: LocalDate): JobPosting = persist(TestFixtures.jobPosting(expiresAt = on.atStartOfDay()))

    private fun program(
        recruitStartDate: LocalDate? = null,
        recruitEndDate: LocalDate = VolunteerProgram.NO_DEADLINE,
        event: Event? = null,
        listed: Boolean = true,
        reopenedAt: LocalDateTime? = null,
    ): VolunteerProgram = persist(
        DeadlineFixtures.program(
            persist(DeadlineFixtures.organization()),
            recruitStartDate = recruitStartDate,
            recruitEndDate = recruitEndDate,
            event = event,
            listed = listed,
            reopenedAt = reopenedAt,
        )
    )

    private fun User.bookmark(event: Event, inCalendar: Boolean = false) = persist(TestFixtures.bookmark(this, event, inCalendar))
    private fun User.bookmark(posting: JobPosting) = persist(TestFixtures.jobBookmark(this, posting))
    private fun User.bookmark(program: VolunteerProgram) = persist(VolunteerBookmark(user = this, program = program))

    /** 북마크한 때는 저장할 때 지금으로 바뀌므로, 예전에 북마크한 것으로 고친다 */
    private fun bookmarkedEarlier(at: LocalDateTime = today.minusDays(20).atTime(10, 0)) {
        entityManager.flush()
        listOf("Bookmark", "JobBookmark", "VolunteerBookmark").forEach {
            entityManager.createQuery("UPDATE $it b SET b.createdAt = :at").setParameter("at", at).executeUpdate()
        }
    }

    private fun slot(hour: Int, date: LocalDate = today, now: LocalDateTime = date.atTime(hour, 0)): DeadlineAlarmSlotPlan {
        entityManager.flush()
        entityManager.clear()
        return planner.planSlot(date.atTime(hour, 0), now)
    }

    private fun DeadlineAlarmSlotPlan.sent(): List<Triple<Long?, DeadlineTarget, Int?>> =
        drafts.map { Triple(it.alarm.userId, it.alarm.target, (it.alarm as BookmarkAlarm).daysBefore) }

    private val Event.target get() = DeadlineTarget(AlarmTargetType.EVENT, id!!)
    private val JobPosting.target get() = DeadlineTarget(AlarmTargetType.JOB_POSTING, id!!)
    private val VolunteerProgram.target get() = DeadlineTarget(AlarmTargetType.VOLUNTEER_PROGRAM, id!!)

    @Nested
    @DisplayName("받는 때")
    inner class Preferences {

        @Test
        fun `설정한 적 없는 사용자는 행사·채용공고·봉사의 3일 전과 하루 전을 아침 9시에 받는다`() {
            val nurse = user()
            val event = eventClosing(today.plusDays(3).atTime(18, 0)).also { nurse.bookmark(it) }
            val job = jobClosing(today.plusDays(1)).also { nurse.bookmark(it) }
            val volunteer = program(recruitEndDate = today.plusDays(3)).also { nurse.bookmark(it) }
            // 기본값에 없는 날
            nurse.bookmark(jobClosing(today.plusDays(7)))
            nurse.bookmark(jobClosing(today))
            nurse.bookmark(jobClosing(today.plusDays(2)))

            assertThat(slot(9).sent()).containsExactlyInAnyOrder(
                Triple(nurse.id, event.target, 3),
                Triple(nurse.id, job.target, 1),
                Triple(nurse.id, volunteer.target, 3),
            )
            assertThat(slot(12).drafts).isEmpty()
            assertThat(slot(20).drafts).isEmpty()
        }

        @Test
        fun `고른 날과 시각에만 받는다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = setOf(7, 0), hour = 12)) }
            val week = jobClosing(today.plusDays(7)).also { nurse.bookmark(it) }
            val sameDay = eventClosing(today.atTime(18, 0)).also { nurse.bookmark(it) }
            nurse.bookmark(jobClosing(today.plusDays(3)))
            // 12시 알림이 늦는 마감
            nurse.bookmark(eventClosing(today.atTime(12, 30)))

            assertThat(slot(9).drafts).isEmpty()
            assertThat(slot(12).sent()).containsExactlyInAnyOrder(Triple(nurse.id, week.target, 7), Triple(nurse.id, sameDay.target, 0))
            assertThat(slot(20).drafts).isEmpty()
        }

        @Test
        fun `하나도 고르지 않은 사용자는 받지 않는다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = emptySet(), applicationStart = false)) }
            listOf(0L, 1L, 3L, 7L).forEach { nurse.bookmark(jobClosing(today.plusDays(it))) }
            nurse.bookmark(event(recruitmentStartAt = today.atTime(10, 0)))
            bookmarkedEarlier()

            assertThat(listOf(9, 12, 20).flatMap { slot(it).drafts }).isEmpty()
        }

        @Test
        fun `늦게 도는 회차는 그 사이 마감한 공고를 뺀다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = setOf(0))) }
            nurse.bookmark(eventClosing(today.atTime(10, 30)))
            val dateOnly = jobClosing(today).also { nurse.bookmark(it) }

            assertThat(slot(9).drafts).hasSize(2)
            assertThat(slot(9, now = today.atTime(11, 0)).sent()).containsExactly(Triple(nurse.id, dateOnly.target, 0))
        }
    }

    @Nested
    @DisplayName("받는 사람")
    inner class Receivers {

        private val event by lazy { eventClosing(today.plusDays(3).atTime(18, 0)) }
        private val job by lazy { jobClosing(today.plusDays(3)) }
        private val volunteer by lazy { program(recruitEndDate = today.plusDays(3)) }

        private fun User.bookmarkAll(inCalendar: Boolean = false) = apply {
            bookmark(event, inCalendar)
            bookmark(job)
            bookmark(volunteer)
        }

        private fun targetsOf(user: User) = slot(9).drafts.filter { it.alarm.userId == user.id }.map { it.alarm.target }

        @Test
        fun `푸시를 껐거나 알림 설정이 없는 사용자는 받지 않는다`() {
            user(AlarmSettings(push = false)).bookmarkAll(inCalendar = true)
            user(settings = null).bookmarkAll(inCalendar = true)

            assertThat(slot(9).drafts).isEmpty()
        }

        @Test
        fun `북마크 알림을 껐으면 캘린더 알림을 켜고 캘린더에 담은 행사만 받는다`() {
            val inCalendar = user(AlarmSettings(bookmark = false, calendar = true)).bookmarkAll(inCalendar = true)
            val notInCalendar = user(AlarmSettings(bookmark = false, calendar = true)).bookmarkAll(inCalendar = false)
            val calendarOff = user(AlarmSettings(bookmark = false, calendar = false)).bookmarkAll(inCalendar = true)

            assertThat(targetsOf(inCalendar)).containsExactly(event.target)
            assertThat(targetsOf(notInCalendar)).isEmpty()
            assertThat(targetsOf(calendarOff)).isEmpty()
        }

        @Test
        fun `기기를 등록하지 않은 사용자는 행사만 받지 않는다`() {
            val nurse = user(hasDevice = false).bookmarkAll()

            assertThat(targetsOf(nurse)).containsExactlyInAnyOrder(job.target, volunteer.target)
        }

        @Test
        fun `기기가 여럿이어도 한 번만 받는다`() {
            val nurse = persist(TestFixtures.user(nickname = "기기둘", providerId = "planner-two", deviceTokens = listOf("t1", "t2"))).bookmarkAll()

            assertThat(targetsOf(nurse)).containsExactlyInAnyOrder(event.target, job.target, volunteer.target)
        }
    }

    @Nested
    @DisplayName("알리지 않는 공고")
    inner class Targets {

        @Test
        fun `승인 대기이거나 끝난 행사, 내려간 공고, 간호사 공고가 아닌 것, 마감을 모르는 것은 알리지 않는다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = allDays)) }
            val closesAt = today.plusDays(3).atTime(18, 0)
            nurse.bookmark(event(recruitmentEndAt = closesAt, status = EventStatus.PENDING, statusGroup = EventStatusGroup.PENDING))
            nurse.bookmark(event(recruitmentEndAt = closesAt, status = EventStatus.FINISHED, statusGroup = EventStatusGroup.FINISHED))
            nurse.bookmark(event(recruitmentEndAt = null))
            nurse.bookmark(persist(TestFixtures.jobPosting(expiresAt = today.plusDays(3).atStartOfDay(), isActive = false)))
            nurse.bookmark(persist(TestFixtures.jobPosting(expiresAt = today.plusDays(3).atStartOfDay(), jobsCd = "999999")))
            nurse.bookmark(persist(TestFixtures.hospitalJobPosting(expiresAt = null)))
            nurse.bookmark(program(recruitEndDate = today.plusDays(3), listed = false))
            nurse.bookmark(program())

            assertThat(listOf(9, 12, 20).flatMap { slot(it).drafts }).isEmpty()
        }

        @Test
        fun `기간 없는 행사가 0시에 종료로 바뀌어도 마감 날 하루는 모집 중으로 본다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = setOf(0))) }
            fun finished(recruitmentEndAt: LocalDateTime, startAt: LocalDateTime? = null) = event(
                recruitmentEndAt = recruitmentEndAt,
                startAt = startAt,
                status = EventStatus.FINISHED,
                statusGroup = EventStatusGroup.FINISHED,
            ).also { nurse.bookmark(it) }

            val closingToday = finished(today.atStartOfDay())
            finished(today.atTime(18, 0))
            finished(today.atStartOfDay(), startAt = today.minusDays(1).atTime(9, 0))

            assertThat(slot(9).sent()).containsExactly(Triple(nurse.id, closingToday.target, 0))
        }
    }

    @Nested
    @DisplayName("접수 시작")
    inner class Opening {

        private fun jobOpening(on: LocalDate, closing: LocalDate = on.plusDays(14)): JobPosting =
            persist(TestFixtures.hospitalJobPosting(expiresAt = closing.atStartOfDay()).apply { applicationStartOn = on })

        @Test
        fun `여는 날 아침 9시 회차에 알린다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, hour = 20)) }
            val event = event(recruitmentStartAt = today.atTime(14, 0)).also { nurse.bookmark(it) }
            val job = jobOpening(today).also { nurse.bookmark(it) }
            val volunteer = program(recruitStartDate = today, recruitEndDate = today.plusDays(20)).also { nurse.bookmark(it) }
            nurse.bookmark(jobOpening(today.plusDays(1)))
            nurse.bookmark(jobOpening(today.minusDays(1)))
            bookmarkedEarlier()

            val drafts = slot(9).drafts
            assertThat(drafts.map { it.alarm.type to it.alarm.target }).containsExactlyInAnyOrder(
                AlarmType.RECRUITMENT_START to event.target,
                AlarmType.JOB_RECRUITMENT_START to job.target,
                AlarmType.VOLUNTEER_RECRUITMENT_START to volunteer.target,
            )
            assertThat(slot(12).drafts).isEmpty()
            assertThat(slot(20).drafts).isEmpty()
        }

        @Test
        fun `이미 연 공고를 뒤늦게 북마크했거나 접수 시작 알림을 껐으면 알리지 않는다`() {
            val late = user()
            val off = user().also { persist(DeadlineFixtures.settings(it, applicationStart = false)) }
            val event = event(recruitmentStartAt = today.atTime(6, 0))
            val job = jobOpening(today)
            late.bookmark(event)
            late.bookmark(job)
            bookmarkedEarlier(today.atTime(8, 0))
            assertThat(slot(9).drafts).isEmpty()

            off.bookmark(event)
            off.bookmark(job)
            bookmarkedEarlier()
            assertThat(slot(9).drafts.map { it.alarm.userId }.distinct()).containsExactly(late.id)
        }

        @Test
        fun `어제까지 모집하던 회차가 있는 봉사와 다시 열린 봉사는 접수 시작으로 알리지 않는다`() {
            val nurse = user()
            val nextSession = program(recruitStartDate = today, recruitEndDate = today.plusDays(9)).also { nurse.bookmark(it) }
            persist(DeadlineFixtures.session(nextSession, today.minusDays(9), today.minusDays(1)))
            persist(DeadlineFixtures.session(nextSession, today, today.plusDays(9)))
            nurse.bookmark(program(recruitStartDate = today, reopenedAt = today.atTime(3, 0)))
            // 지난 회차와 이번 회차 사이에 쉰 카드는 새로 여는 것이다
            val afterBreak = program(recruitStartDate = today, recruitEndDate = today.plusDays(9)).also { nurse.bookmark(it) }
            persist(DeadlineFixtures.session(afterBreak, today.minusDays(9), today.minusDays(3)))
            persist(DeadlineFixtures.session(afterBreak, today, today.plusDays(9)))
            bookmarkedEarlier()

            assertThat(slot(9).drafts.map { it.alarm.target }).containsExactly(afterBreak.target)
        }
    }

    @Nested
    @DisplayName("같은 공고를 여러 출처에서 북마크")
    inner class Copies {

        private fun copyOf(original: JobPosting, closing: LocalDate): JobPosting =
            persist(TestFixtures.alioJobPosting(expiresAt = closing.atStartOfDay(), duplicateOfId = original.id))

        @Test
        fun `우선 출처의 마감으로 한 번만 알린다`() {
            val nurse = user()
            val original = jobClosing(today.plusDays(3)).also { nurse.bookmark(it) }
            val copy = copyOf(original, closing = today.plusDays(3)).also { nurse.bookmark(it) }

            assertThat(slot(9).sent()).containsExactly(Triple(nurse.id, original.target, 3))
            assertThat(copy.id).isNotNull()
        }

        @Test
        fun `출처마다 마감이 며칠 달라도 우선 출처의 날에만 알린다`() {
            val nurse = user()
            val original = jobClosing(today.plusDays(5)).also { nurse.bookmark(it) }
            copyOf(original, closing = today.plusDays(3)).also { nurse.bookmark(it) }

            // 겹친 공고는 오늘이 3일 전이지만 우선 출처는 아직 5일 남았다
            assertThat(slot(9).drafts).isEmpty()
            assertThat(slot(9, today.plusDays(2)).sent()).containsExactly(Triple(nurse.id, original.target, 3))
        }

        @Test
        fun `한쪽만 북마크했으면 그 공고로 알린다`() {
            val nurse = user()
            val original = jobClosing(today.plusDays(3))
            val copy = copyOf(original, closing = today.plusDays(3)).also { nurse.bookmark(it) }

            assertThat(slot(9).sent()).containsExactly(Triple(nurse.id, copy.target, 3))
        }

        @Test
        fun `우선 출처가 내려갔으면 남은 공고로 알린다`() {
            val nurse = user()
            val original = persist(TestFixtures.jobPosting(expiresAt = today.plusDays(3).atStartOfDay(), isActive = false)).also { nurse.bookmark(it) }
            val copy = copyOf(original, closing = today.plusDays(3)).also { nurse.bookmark(it) }

            assertThat(slot(9).sent()).containsExactly(Triple(nurse.id, copy.target, 3))
        }

        @Test
        fun `봉사 카드와 그 행사를 둘 다 북마크했으면 행사로 한 번 알린다`() {
            val both = user()
            val cardOnly = user()
            val event = event(recruitmentEndAt = today.atTime(15, 0))
            val card = program(recruitEndDate = today, event = event)
            listOf(both, cardOnly).forEach { persist(DeadlineFixtures.settings(it, daysBefore = setOf(0), hour = 9)) }
            both.bookmark(event)
            both.bookmark(card)
            cardOnly.bookmark(card)

            val plan = slot(9)
            assertThat(plan.sent()).containsExactlyInAnyOrder(Triple(both.id, event.target, 0), Triple(cardOnly.id, card.target, 0))
            // 카드에는 날짜만 있지만 시각은 행사에서 가져온다
            assertThat(plan.drafts.map { (it.alarm as BookmarkAlarm).bookmark.closesAt }).containsOnly(today.atTime(15, 0))
        }
    }

    @Nested
    @DisplayName("지원한 곳")
    inner class Applied {

        private fun User.applyTo(posting: JobPosting, detail: JobApplicationDetail): JobPosting = posting.also {
            persist(DeadlineFixtures.application(this, it, detail))
        }

        private fun sentAt(hour: Int, date: LocalDate = today): List<Triple<Long?, DeadlineTarget, AlarmType>> =
            slot(hour, date).drafts.map { Triple(it.alarm.userId, it.alarm.target, it.alarm.type) }

        private val announcedToday = JobApplicationDetail(appliedOn = today, documentResultOn = today)

        @Test
        fun `발표는 그날 9시 회차에, 면접은 전날 20시 회차에 알린다`() {
            val nurse = user()
            val document = nurse.applyTo(jobClosing(today), announcedToday)
            val interview = nurse.applyTo(jobClosing(today), JobApplicationDetail(appliedOn = today, interviewOn = today.plusDays(1), interviewUntil = today.plusDays(3)))
            val final = nurse.applyTo(jobClosing(today), JobApplicationDetail(appliedOn = today, documentResultOn = today.minusDays(9), finalResultOn = today))

            assertThat(sentAt(9)).containsExactlyInAnyOrder(
                Triple(nurse.id, document.target, AlarmType.JOB_DOCUMENT_RESULT),
                Triple(nurse.id, final.target, AlarmType.JOB_FINAL_RESULT),
            )
            assertThat(sentAt(12)).isEmpty()
            assertThat(sentAt(20)).containsExactly(Triple(nurse.id, interview.target, AlarmType.JOB_INTERVIEW))
            assertThat(sentAt(20, today.plusDays(1))).isEmpty()
        }

        @Test
        fun `마감하고 내려간 공고도, 북마크 알림을 꺼 둔 사람에게도 알린다`() {
            val nurse = user(AlarmSettings(bookmark = false, calendar = false), hasDevice = false)
            val closed = nurse.applyTo(persist(TestFixtures.jobPosting(expiresAt = today.minusDays(5).atStartOfDay(), isActive = false)), announcedToday)

            assertThat(sentAt(9)).containsExactly(Triple(nurse.id, closed.target, AlarmType.JOB_DOCUMENT_RESULT))
        }

        @Test
        fun `지원하기 전이거나, 알림을 껐거나, 목록에서 뺐거나, 푸시를 껐거나, 공고가 지워졌으면 알리지 않는다`() {
            val nurse = user()
            nurse.applyTo(jobClosing(today), announcedToday.copy(appliedOn = null))
            nurse.applyTo(jobClosing(today), announcedToday.copy(alarm = false))
            persist(DeadlineFixtures.application(nurse, jobClosing(today), announcedToday).apply { stamp.mark(2, 2, 1, deleted = true) })
            persist(JobApplication(JobApplicationId(nurse.id!!, 999_999_999L), nurse, null, announcedToday))
            user(AlarmSettings(push = false)).applyTo(jobClosing(today), announcedToday)
            user(settings = null).applyTo(jobClosing(today), announcedToday)

            assertThat(sentAt(9)).isEmpty()
        }

        @Test
        fun `북마크한 공고에 지원했으면 마감과 발표를 따로 알린다`() {
            val nurse = user()
            val posting = nurse.applyTo(jobClosing(today.plusDays(1)), announcedToday).also { nurse.bookmark(it) }

            assertThat(sentAt(9)).containsExactlyInAnyOrder(
                Triple(nurse.id, posting.target, AlarmType.JOB_RECRUITMENT_END),
                Triple(nurse.id, posting.target, AlarmType.JOB_DOCUMENT_RESULT),
            )
        }
    }

    @Nested
    @DisplayName("이미 올린 알람")
    inner class AlreadyRaised {

        private fun alarm(user: User, event: Event? = null, job: JobPosting? = null, type: AlarmType, createdAt: LocalDateTime): Alarm {
            val alarm = persist(Alarm(user = user, event = event, jobPosting = job, type = type, title = "지난 알림"))
            entityManager.flush()
            entityManager.createQuery("UPDATE Alarm a SET a.createdAt = :at WHERE a.id = :id")
                .setParameter("at", createdAt).setParameter("id", alarm.id).executeUpdate()
            return alarm
        }

        @Test
        fun `오늘 올린 것은 건너뛰고 회차의 알림 수에는 넣는다`() {
            val nurse = user()
            val sent = eventClosing(today.plusDays(1).atTime(18, 0)).also { nurse.bookmark(it) }
            val left = jobClosing(today.plusDays(1)).also { nurse.bookmark(it) }
            alarm(nurse, event = sent, type = AlarmType.RECRUITMENT_END, createdAt = today.atTime(9, 0, 1))

            val plan = slot(9, now = today.atTime(9, 5))

            assertThat(plan.sent()).containsExactly(Triple(nurse.id, left.target, 1))
            assertThat(plan.total).isEqualTo(2)
        }

        @Test
        fun `전에 올린 것은 그 알람을 다시 올린다`() {
            val nurse = user()
            val other = user()
            val event = eventClosing(today.plusDays(1).atTime(18, 0))
            val job = jobClosing(today.plusDays(1))
            listOf(nurse, other).forEach {
                it.bookmark(event)
                it.bookmark(job)
            }
            val eventAlarm = alarm(nurse, event = event, type = AlarmType.RECRUITMENT_END, createdAt = today.minusDays(2).atTime(9, 0))
            // 채용 알람은 DB 가 겹침을 막지 않는다. 여럿이면 가장 나중 것을 다시 올린다
            alarm(nurse, job = job, type = AlarmType.JOB_RECRUITMENT_END, createdAt = today.minusDays(2).atTime(9, 0))
            val latest = alarm(nurse, job = job, type = AlarmType.JOB_RECRUITMENT_END, createdAt = today.minusDays(1).atTime(9, 0))
            // 종류가 다른 알람은 다른 소식이다
            alarm(nurse, event = event, type = AlarmType.EVENT_CHANGED, createdAt = today.atTime(8, 0))

            val previous = slot(9).drafts.associate { (it.alarm.userId to it.alarm.target) to it.previousAlarmId }

            assertThat(previous).isEqualTo(
                mapOf(
                    (nurse.id to event.target) to eventAlarm.id,
                    (nurse.id to job.target) to latest.id,
                    (other.id to event.target) to null,
                    (other.id to job.target) to null,
                )
            )
        }
    }

    @Nested
    @DisplayName("다음에 올 알림")
    inner class Upcoming {

        private fun upcoming(user: User, now: LocalDateTime, size: Int = 20): List<Pair<LocalDateTime, DeadlineTarget>> {
            entityManager.flush()
            entityManager.clear()
            return planner.findUpcoming(user.id!!, now, size).map { (alarm, _) -> alarm.at to alarm.target }
        }

        @Test
        fun `회차마다 실제로 보내는 것과 같다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = allDays, hour = 12)) }
            nurse.bookmark(eventClosing(today.plusDays(2).atTime(11, 0)))
            nurse.bookmark(event(recruitmentStartAt = today.plusDays(2).atTime(6, 0), recruitmentEndAt = today.plusDays(9).atTime(23, 0)))
            val original = jobClosing(today.plusDays(8)).also { nurse.bookmark(it) }
            nurse.bookmark(persist(TestFixtures.alioJobPosting(expiresAt = today.plusDays(4).atStartOfDay(), duplicateOfId = original.id)))
            nurse.bookmark(persist(TestFixtures.hospitalJobPosting(expiresAt = null)))
            nurse.bookmark(program(recruitStartDate = today.plusDays(1), recruitEndDate = today.plusDays(5)))
            bookmarkedEarlier()

            val sent = (0L..9L).map(today::plusDays).flatMap { date ->
                listOf(9, 12, 20).flatMap { hour -> slot(hour, date).drafts.map { it.alarm.at to it.alarm.target } }
            }

            assertThat(upcoming(nurse, now = today.atTime(0, 0))).containsExactlyInAnyOrderElementsOf(sent)
            assertThat(sent).hasSize(14)
        }

        @Test
        fun `지원한 곳의 발표와 면접도 마감과 함께 가까운 것부터 준다`() {
            val nurse = user()
            val bookmarked = jobClosing(today.plusDays(4)).also { nurse.bookmark(it) }
            val applied = jobClosing(today)
            val schedule = JobApplicationDetail(
                appliedOn = today, documentResultOn = today, interviewOn = today.plusDays(2), finalResultOn = today.plusDays(30),
            )
            persist(DeadlineFixtures.application(nurse, applied, schedule))
            persist(DeadlineFixtures.application(nurse, jobClosing(today), schedule.copy(alarm = false)))
            persist(DeadlineFixtures.application(user(), jobClosing(today), schedule))

            assertThat(upcoming(nurse, now = today.atTime(8, 0))).containsExactly(
                today.atTime(9, 0) to applied.target,
                today.plusDays(1).atTime(9, 0) to bookmarked.target,
                today.plusDays(1).atTime(20, 0) to applied.target,
                today.plusDays(3).atTime(9, 0) to bookmarked.target,
                today.plusDays(30).atTime(9, 0) to applied.target,
            )
            assertThat(upcoming(nurse, now = today.atTime(9, 0)).first().second).isEqualTo(bookmarked.target)
        }

        @Test
        fun `가까운 것부터 정해 준 수만큼, 지난 시각과 오늘 이미 받은 것은 빼고 준다`() {
            val nurse = user().also { persist(DeadlineFixtures.settings(it, daysBefore = allDays, hour = 12)) }
            val sameDay = jobClosing(today).also { nurse.bookmark(it) }
            val later = jobClosing(today.plusDays(3)).also { nurse.bookmark(it) }

            assertThat(upcoming(nurse, now = today.atTime(9, 0), size = 3)).containsExactly(
                today.atTime(12, 0) to sameDay.target,
                today.atTime(12, 0) to later.target,
                today.plusDays(2).atTime(12, 0) to later.target,
            )
            assertThat(upcoming(nurse, now = today.atTime(12, 0), size = 1)).containsExactly(today.plusDays(2).atTime(12, 0) to later.target)

            // 오전에 받는 시각을 12시로 바꾼 사용자: 아침에 받은 것은 12시에 또 오지 않는다
            persist(Alarm(user = entityManager.getReference(User::class.java, nurse.id), jobPosting = sameDay.let { entityManager.getReference(JobPosting::class.java, it.id) }, type = AlarmType.JOB_RECRUITMENT_END, title = "아침에 받은 알림"))
            assertThat(upcoming(nurse, now = today.atTime(10, 0)).first()).isEqualTo(today.atTime(12, 0) to later.target)
        }

        @Test
        fun `알림을 받지 않는 사용자는 비어 있고, 남의 북마크는 나오지 않는다`() {
            val silent = user(AlarmSettings(push = false))
            val bookmarkOff = user(AlarmSettings(bookmark = false, calendar = false))
            val other = user()
            listOf(silent, bookmarkOff).forEach { it.bookmark(jobClosing(today.plusDays(5))) }

            assertThat(listOf(silent, bookmarkOff, other).flatMap { upcoming(it, today.atTime(0, 0)) }).isEmpty()
        }
    }

    @Test
    fun `이름과 내용에 쓸 글을 함께 준다`() {
        val nurse = user()
        nurse.bookmark(eventClosing(today.plusDays(1).atTime(18, 0)))
        nurse.bookmark(persist(TestFixtures.jobPosting(title = "신규간호사 채용", companyName = "가람대학교병원", expiresAt = today.plusDays(1).atStartOfDay())))
        nurse.bookmark(program(recruitEndDate = today.plusDays(1)))

        val labels = slot(9).drafts.map { it.label.name to it.label.detail }

        assertThat(labels).containsExactlyInAnyOrder(
            "중환자간호 실무 세미나" to "가람간호학회",
            "가람대학교병원" to "신규간호사 채용",
            "병동 식사 보조 봉사" to "가람복지관",
        )
    }
}
