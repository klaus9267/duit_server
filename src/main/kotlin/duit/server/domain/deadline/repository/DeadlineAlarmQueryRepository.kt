package duit.server.domain.deadline.repository

import com.querydsl.core.Tuple
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.core.types.dsl.DateTimePath
import com.querydsl.jpa.JPAExpressions
import com.querydsl.jpa.impl.JPAQueryFactory
import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.bookmark.entity.QBookmark
import duit.server.domain.deadline.dto.AppliedPosting
import duit.server.domain.deadline.dto.BookmarkedDeadline
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.dto.DeadlineTargetLabel
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.deadline.entity.QDeadlineAlarmSettings
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.entity.QEvent
import duit.server.domain.event.entity.QEventHost
import duit.server.domain.host.entity.QHost
import duit.server.domain.job.entity.QCompany
import duit.server.domain.job.entity.QJobBookmark
import duit.server.domain.job.entity.QJobPosting
import duit.server.domain.job.entity.SelectionSchedule
import duit.server.domain.job.repository.JobPostingListing
import duit.server.domain.jobapplication.entity.QJobApplication
import duit.server.domain.user.entity.QUser
import duit.server.domain.user.entity.QUserDeviceToken
import duit.server.domain.volunteer.entity.QVolunteerBookmark
import duit.server.domain.volunteer.entity.QVolunteerOrganization
import duit.server.domain.volunteer.entity.QVolunteerPosting
import duit.server.domain.volunteer.entity.QVolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerProgram
import org.springframework.stereotype.Repository
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 마감 알림을 받을 사람과 그 사람이 북마크하거나 지원한 공고를 찾는다. 회차 발송(모든 사용자)과 "다음에 올 알림"(한 사용자)이 같은 조건을 쓴다.
 *
 * - 행사: 승인된 행사 중 끝나지 않은 것. 받는 사람은 행사 시작 알림과 같다 (`BookmarkRepository.findEligibleUsersForAlarms`).
 * - 채용공고: 진행 중인 간호사 공고. 봉사: 봉사 목록에 보이는 카드. 받는 사람은 푸시와 북마크 알림을 켠 사용자.
 * - 지원한 곳: 지원했다고 적고 알림을 켜 둔 공고. 마감해서 내려간 공고도 알린다. 받는 사람은 푸시를 켠 사용자.
 *
 * 같은 공고를 여러 출처에서 북마크했으면 모두 돌려준다. 어느 것으로 알릴지는 규칙이 정한다.
 * SQL 수는 사용자나 공고 수와 상관없다. 엔티티 대신 필요한 값만 읽는다.
 */
@Repository
class DeadlineAlarmQueryRepository(
    private val queryFactory: JPAQueryFactory,
) {
    private val user = QUser.user
    private val settings = QDeadlineAlarmSettings.deadlineAlarmSettings
    private val deviceToken = QUserDeviceToken.userDeviceToken
    private val event = QEvent.event
    private val eventBookmark = QBookmark.bookmark
    private val eventHost = QEventHost.eventHost
    private val host = QHost.host
    private val jobPosting = QJobPosting.jobPosting
    private val jobBookmark = QJobBookmark.jobBookmark
    private val company = QCompany.company
    private val program = QVolunteerProgram.volunteerProgram
    private val programBookmark = QVolunteerBookmark.volunteerBookmark
    private val programEvent = QEvent("programEvent")
    private val organization = QVolunteerOrganization.volunteerOrganization
    private val session = QVolunteerPosting.volunteerPosting
    private val application = QJobApplication.jobApplication

    private val wantsBookmarkAlarms: BooleanExpression =
        user.alarmSettings().push.isTrue.and(user.alarmSettings().bookmark.isTrue)

    /** 행사는 북마크 알림을 껐어도 캘린더 알림을 켜고 캘린더에 담았으면 알린다. 기기를 등록한 사용자만 받는다 */
    private val wantsEventAlarms: BooleanExpression = user.alarmSettings().push.isTrue
        .and(
            user.alarmSettings().bookmark.isTrue
                .or(user.alarmSettings().calendar.isTrue.and(eventBookmark.isAddedToCalendar.isTrue))
        )
        .and(JPAExpressions.selectOne().from(deviceToken).where(deviceToken.user().id.eq(user.id)).exists())

    private val isOpenNursePosting: BooleanExpression =
        jobPosting.isActive.isTrue.and(JobPostingListing.nurseTarget(jobPosting))

    private val wantsChanges: BooleanExpression =
        settings.postingChanged.isTrue.orDefault(DeadlineAlarmPreference.DEFAULT.postingChanged)

    /** 알림을 [hour] 시에 받는 사용자의 북마크 중, 마감까지 고를 수 있는 날([DeadlineAlarmPreference.DAYS_BEFORE])만큼 남은 것 */
    fun findClosing(today: LocalDate, hour: Int): List<BookmarkedDeadline> {
        val days = DeadlineAlarmPreference.DAYS_BEFORE.map { today.plusDays(it.toLong()) }
        val receivesAt = settings.alarmHour.eq(hour).orDefault(DeadlineAlarmPreference.DEFAULT.hour == hour)
        val due = events(today, event.recruitmentEndAt.isOn(days), receivesAt) +
            jobPostings(jobPosting.expiresAt.isOn(days), receivesAt) +
            volunteerPrograms(program.recruitEndDate.`in`(days), receivesAt)
        return due + copiesOf(due, today, eventNotOver = eventNotClosed(today), jobPostingNotOver = jobPostingNotClosed(today))
    }

    /** 오늘 접수를 시작하는 북마크 */
    fun findOpening(today: LocalDate): List<BookmarkedDeadline> {
        val due = events(today, event.recruitmentStartAt.isOn(listOf(today))) +
            jobPostings(jobPosting.applicationStartOn.eq(today)) +
            volunteerPrograms(program.recruitStartDate.eq(today), opensForFirstTime(today))
        return due + copiesOf(due, today, eventNotOver = eventNotOpened(today), jobPostingNotOver = jobPostingNotOpened(today))
    }

    /** [userId] 의 북마크 중 마감이 오늘이거나 그 뒤인 것 */
    fun findClosingOf(userId: Long, today: LocalDate): List<BookmarkedDeadline> =
        events(today, user.id.eq(userId), eventNotClosed(today)) +
            jobPostings(user.id.eq(userId), jobPostingNotClosed(today)) +
            volunteerPrograms(user.id.eq(userId), program.recruitEndDate.goe(today), program.recruitEndDate.ne(VolunteerProgram.NO_DEADLINE))

    /** [findClosingOf] 와 같지만 알림을 꺼 두었어도 준다. 캘린더에 넣을 것을 찾을 때 쓴다 */
    fun findBookmarkedClosingOf(userId: Long, today: LocalDate): List<BookmarkedDeadline> =
        events(today, user.id.eq(userId), eventNotClosed(today), wanted = null) +
            jobPostings(user.id.eq(userId), jobPostingNotClosed(today), wanted = null) +
            volunteerPrograms(
                user.id.eq(userId), program.recruitEndDate.goe(today), program.recruitEndDate.ne(VolunteerProgram.NO_DEADLINE), wanted = null,
            )

    /** [userId] 의 북마크 중 오늘이나 그 뒤에 접수를 시작하는 것 */
    fun findOpeningOf(userId: Long, today: LocalDate): List<BookmarkedDeadline> =
        events(today, user.id.eq(userId), eventNotOpened(today)) +
            jobPostings(user.id.eq(userId), jobPostingNotOpened(today)) +
            volunteerPrograms(user.id.eq(userId), program.recruitStartDate.goe(today), opensForFirstTime(today))

    /** 지원한 곳 중 오늘 발표하거나 내일 면접을 보는 것 */
    fun findApplied(today: LocalDate): List<AppliedPosting> {
        val detail = application.detail()
        return applied(
            detail.documentResultOn.eq(today).or(detail.finalResultOn.eq(today)).or(detail.interviewOn.eq(today.plusDays(1)))
        )
    }

    /** [userId] 가 지원한 곳 중 기다리는 날이 남은 것 */
    fun findAppliedOf(userId: Long, today: LocalDate): List<AppliedPosting> {
        val detail = application.detail()
        return applied(
            user.id.eq(userId),
            detail.documentResultOn.goe(today).or(detail.finalResultOn.goe(today)).or(detail.interviewOn.gt(today)),
        )
    }

    /** 바뀐 공고를 북마크하고, 공고가 바뀌면 알려 달라고 한 사람. 그 사이 내려간 공고는 뺀다 */
    fun findJobChangeReceivers(jobPostingIds: Collection<Long>): List<JobChangeReceiver> =
        jobPostingIds.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { ids ->
            queryFactory.select(user.id, jobPosting.id)
                .from(jobBookmark)
                .join(jobBookmark.jobPosting(), jobPosting)
                .join(jobBookmark.user(), user)
                .leftJoin(settings).on(settings.userId.eq(user.id))
                .where(jobPosting.id.`in`(ids), isOpenNursePosting, wantsBookmarkAlarms, wantsChanges)
                .fetch()
                .map { JobChangeReceiver(userId = it.get(user.id)!!, jobPostingId = it.get(jobPosting.id)!!) }
        }

    fun findEventChangeReceiverIds(eventId: Long): List<Long> =
        queryFactory.select(user.id)
            .from(eventBookmark)
            .join(eventBookmark.user(), user)
            .leftJoin(settings).on(settings.userId.eq(user.id))
            .where(eventBookmark.event().id.eq(eventId), wantsEventAlarms, wantsChanges)
            .fetch()

    fun findLabels(targets: Collection<DeadlineTarget>): Map<DeadlineTarget, DeadlineTargetLabel> =
        targets.groupBy({ it.type }, { it.id }).flatMap { (type, ids) ->
            ids.distinct().chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { chunk ->
                when (type) {
                    AlarmTargetType.EVENT -> eventLabels(chunk)
                    AlarmTargetType.JOB_POSTING -> jobPostingLabels(chunk)
                    AlarmTargetType.VOLUNTEER_PROGRAM -> volunteerProgramLabels(chunk)
                }.map { (id, label) -> DeadlineTarget(type, id) to label }
            }
        }.toMap()

    private fun eventNotClosed(today: LocalDate): BooleanExpression = event.recruitmentEndAt.goe(today.atStartOfDay())

    private fun eventNotOpened(today: LocalDate): BooleanExpression = event.recruitmentStartAt.goe(today.atStartOfDay())

    private fun jobPostingNotClosed(today: LocalDate): BooleanExpression = jobPosting.expiresAt.goe(today.atStartOfDay())

    private fun jobPostingNotOpened(today: LocalDate): BooleanExpression = jobPosting.applicationStartOn.goe(today)

    /**
     * [due] 와 같은 공고를 다른 출처에서 북마크한 것. 출처마다 마감이 며칠 다를 수 있어 [due] 에는 한쪽만 들어 있을 수 있다.
     * 함께 돌려줘야 우선 출처의 날짜로 한 번만 알린다 ([duit.server.domain.deadline.service.DeadlineAlarmRules])
     */
    private fun copiesOf(
        due: List<BookmarkedDeadline>,
        today: LocalDate,
        eventNotOver: BooleanExpression,
        jobPostingNotOver: BooleanExpression,
    ): List<BookmarkedDeadline> {
        val originals = due.filter { it.original != it.target }.map(BookmarkedDeadline::original).distinct()
            .groupBy(DeadlineTarget::type, DeadlineTarget::id)
        val eventCopies = originals[AlarmTargetType.EVENT].orEmpty().chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { ids -> events(today, event.id.`in`(ids), eventNotOver) }
        val jobPostingCopies = originals[AlarmTargetType.JOB_POSTING].orEmpty().chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { ids -> jobPostings(jobPosting.id.`in`(ids).or(jobPosting.duplicateOfId.`in`(ids)), jobPostingNotOver) }
        return eventCopies + jobPostingCopies
    }

    /** [wanted] 는 알림을 받는 사람인지다. null 이면 가리지 않는다 */
    private fun events(
        today: LocalDate,
        vararg conditions: BooleanExpression,
        wanted: BooleanExpression? = wantsEventAlarms,
    ): List<BookmarkedDeadline> = queryFactory
        .select(user.id, event.id, event.recruitmentEndAt, event.recruitmentStartAt, eventBookmark.createdAt, settings)
        .from(eventBookmark)
        .join(eventBookmark.event(), event)
        .join(eventBookmark.user(), user)
        .leftJoin(settings).on(settings.userId.eq(user.id))
        .where(event.status.ne(EventStatus.PENDING), notFinished(today), wanted, *conditions)
        .fetch()
        .map { row ->
            val target = DeadlineTarget(AlarmTargetType.EVENT, row.get(event.id)!!)
            BookmarkedDeadline(
                userId = row.get(user.id)!!,
                target = target,
                original = target,
                priority = EVENT_PRIORITY,
                closesAt = row.get(event.recruitmentEndAt),
                opensAt = row.get(event.recruitmentStartAt),
                bookmarkedAt = row.get(eventBookmark.createdAt),
                preference = preferenceOf(row),
            )
        }

    /**
     * 행사 기간이 없는 행사는 모집 마감 시각에 종료로 바뀐다. 마감 날짜만 아는 행사(0시)는 마감 날이 되자마자 종료가 되므로,
     * 그날 하루는 아직 모집 중인 것으로 본다
     */
    private fun notFinished(today: LocalDate): BooleanExpression = event.statusGroup.eq(EventStatusGroup.ACTIVE)
        .or(
            event.statusGroup.eq(EventStatusGroup.FINISHED)
                .and(event.startAt.isNull)
                .and(event.recruitmentEndAt.eq(today.atStartOfDay()))
        )

    private fun jobPostings(
        vararg conditions: BooleanExpression,
        wanted: BooleanExpression? = wantsBookmarkAlarms,
    ): List<BookmarkedDeadline> = queryFactory
        .select(
            user.id, jobPosting.id, jobPosting.duplicateOfId, jobPosting.sourceType,
            jobPosting.expiresAt, jobPosting.applicationStartOn, jobBookmark.createdAt, settings,
        )
        .from(jobBookmark)
        .join(jobBookmark.jobPosting(), jobPosting)
        .join(jobBookmark.user(), user)
        .leftJoin(settings).on(settings.userId.eq(user.id))
        .where(isOpenNursePosting, wanted, *conditions)
        .fetch()
        .map { row ->
            val id = row.get(jobPosting.id)!!
            BookmarkedDeadline(
                userId = row.get(user.id)!!,
                target = DeadlineTarget(AlarmTargetType.JOB_POSTING, id),
                original = DeadlineTarget(AlarmTargetType.JOB_POSTING, row.get(jobPosting.duplicateOfId) ?: id),
                // SourceType 은 우선 출처부터 적혀 있다
                priority = row.get(jobPosting.sourceType)!!.ordinal,
                closesAt = row.get(jobPosting.expiresAt),
                opensAt = row.get(jobPosting.applicationStartOn)?.atStartOfDay(),
                bookmarkedAt = row.get(jobBookmark.createdAt),
                preference = preferenceOf(row),
            )
        }

    private fun volunteerPrograms(
        vararg conditions: BooleanExpression,
        wanted: BooleanExpression? = wantsBookmarkAlarms,
    ): List<BookmarkedDeadline> = queryFactory
        .select(
            user.id, program.id, program.eventId, program.recruitEndDate, program.recruitStartDate,
            programEvent.recruitmentEndAt, programEvent.recruitmentStartAt, programBookmark.createdAt, settings,
        )
        .from(programBookmark)
        .join(programBookmark.program(), program)
        .join(programBookmark.user(), user)
        .leftJoin(program.event(), programEvent)
        .leftJoin(settings).on(settings.userId.eq(user.id))
        .where(program.listed.isTrue, wanted, *conditions)
        .fetch()
        .map { row ->
            val target = DeadlineTarget(AlarmTargetType.VOLUNTEER_PROGRAM, row.get(program.id)!!)
            BookmarkedDeadline(
                userId = row.get(user.id)!!,
                target = target,
                // DU-IT 행사가 있는 카드는 그 행사와 같은 공고다
                original = row.get(program.eventId)?.let { DeadlineTarget(AlarmTargetType.EVENT, it) } ?: target,
                priority = VOLUNTEER_PRIORITY,
                closesAt = row.get(program.recruitEndDate)!!.takeIf { it != VolunteerProgram.NO_DEADLINE }
                    ?.withTimeOf(row.get(programEvent.recruitmentEndAt)),
                opensAt = row.get(program.recruitStartDate)?.withTimeOf(row.get(programEvent.recruitmentStartAt)),
                bookmarkedAt = row.get(programBookmark.createdAt),
                preference = preferenceOf(row),
            )
        }

    /**
     * 모집 예정이던 카드가 처음 열리는 것인지. 카드는 회차를 모은 것이라, 어제까지 모집하던 회차가 있으면 다음 회차로 넘어갔을 뿐이다.
     * 마감했다가 오늘 다시 열린 카드는 "다시 열림" 알림이 따로 있다 (VolunteerNotificationService)
     */
    private fun opensForFirstTime(today: LocalDate): BooleanExpression = program.recruitStartDate.gt(today).or(
        program.reopenedAt.isNull.or(program.reopenedAt.lt(today.atStartOfDay())).and(
            JPAExpressions.selectOne().from(session).where(
                session.program().id.eq(program.id),
                session.recruitStartDate.isNull.or(session.recruitStartDate.lt(today)),
                session.recruitEndDate.isNull.or(session.recruitEndDate.goe(today.minusDays(1))),
            ).notExists()
        )
    )

    private fun applied(vararg conditions: BooleanExpression): List<AppliedPosting> {
        val detail = application.detail()
        return queryFactory
            .select(user.id, jobPosting.id, detail.documentResultOn, detail.interviewOn, detail.interviewUntil, detail.finalResultOn)
            .from(application)
            .join(application.user(), user)
            .join(jobPosting).on(jobPosting.id.eq(application.id().jobPostingId))
            .where(
                application.stamp().deleted.isFalse, detail.appliedOn.isNotNull, detail.alarm.isTrue,
                user.alarmSettings().push.isTrue, *conditions,
            )
            .fetch()
            .map { row ->
                AppliedPosting(
                    userId = row.get(user.id)!!,
                    jobPostingId = row.get(jobPosting.id)!!,
                    schedule = SelectionSchedule(
                        documentResultOn = row.get(detail.documentResultOn),
                        interviewOn = row.get(detail.interviewOn),
                        interviewUntil = row.get(detail.interviewUntil),
                        finalResultOn = row.get(detail.finalResultOn),
                    ),
                )
            }
    }

    private fun eventLabels(ids: Collection<Long>): List<Pair<Long, DeadlineTargetLabel>> = queryFactory
        .select(event.id, event.title, host.name)
        .from(event)
        .leftJoin(eventHost).on(eventHost.event().id.eq(event.id))
        .leftJoin(eventHost.host(), host)
        .where(event.id.`in`(ids))
        .orderBy(eventHost.sortOrder.asc())
        .fetch()
        .distinctBy { it.get(event.id) }
        .map { it.get(event.id)!! to DeadlineTargetLabel(name = it.get(event.title)!!, detail = it.get(host.name)) }

    private fun jobPostingLabels(ids: Collection<Long>): List<Pair<Long, DeadlineTargetLabel>> = queryFactory
        .select(jobPosting.id, company.corpNm, jobPosting.wantedTitle)
        .from(jobPosting)
        .leftJoin(jobPosting.company(), company)
        .where(jobPosting.id.`in`(ids))
        .fetch()
        .map {
            val companyName = it.get(company.corpNm)?.takeIf(String::isNotBlank)
            val title = it.get(jobPosting.wantedTitle)?.takeIf(String::isNotBlank)
            it.get(jobPosting.id)!! to DeadlineTargetLabel(
                name = companyName ?: title ?: "채용공고",
                detail = title.takeIf { companyName != null },
            )
        }

    private fun volunteerProgramLabels(ids: Collection<Long>): List<Pair<Long, DeadlineTargetLabel>> = queryFactory
        .select(program.id, program.title, organization.name, program.eventId)
        .from(program)
        .join(program.organization(), organization)
        .where(program.id.`in`(ids))
        .fetch()
        .map {
            it.get(program.id)!! to DeadlineTargetLabel(
                name = it.get(program.title)!!,
                detail = it.get(organization.name),
                eventId = it.get(program.eventId),
            )
        }

    private fun preferenceOf(row: Tuple): DeadlineAlarmPreference =
        row.get(settings)?.toPreference() ?: DeadlineAlarmPreference.DEFAULT

    /** 설정을 저장한 적 없는 사용자는 기본값([default])을 따른다 */
    private fun BooleanExpression.orDefault(default: Boolean): BooleanExpression =
        if (default) or(settings.userId.isNull) else this

    private fun DateTimePath<LocalDateTime>.isOn(days: Collection<LocalDate>): BooleanExpression =
        days.map { goe(it.atStartOfDay()).and(lt(it.plusDays(1).atStartOfDay())) }.reduce(BooleanExpression::or)

    /** 봉사 카드에는 날짜만 있다. DU-IT 행사와 같은 날이면 시각은 행사에서 가져온다 */
    private fun LocalDate.withTimeOf(eventTime: LocalDateTime?): LocalDateTime =
        eventTime?.takeIf { it.toLocalDate() == this } ?: atStartOfDay()

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000

        /** 봉사 카드와 그 DU-IT 행사를 둘 다 북마크했으면 행사로 알린다 */
        private const val EVENT_PRIORITY = 0
        private const val VOLUNTEER_PRIORITY = 1
    }
}

data class JobChangeReceiver(val userId: Long, val jobPostingId: Long)
