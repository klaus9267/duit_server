package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.deadline.dto.AppliedPosting
import duit.server.domain.deadline.dto.BookmarkedDeadline
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.dto.isDateOnly
import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionStep
import java.time.LocalDateTime

enum class DeadlineAlarmKind {
    /** 마감 며칠 전과 당일 */
    DEADLINE,

    /** 접수를 시작하는 날 */
    APPLICATION_START,

    /** 지원한 곳의 서류 발표 날 */
    DOCUMENT_RESULT,

    /** 지원한 곳의 면접 전날 */
    INTERVIEW,

    /** 지원한 곳의 최종 발표 날 */
    FINAL_RESULT;

    fun alarmTypeOf(target: AlarmTargetType): AlarmType = when (this) {
        DEADLINE -> when (target) {
            AlarmTargetType.EVENT -> AlarmType.RECRUITMENT_END
            AlarmTargetType.JOB_POSTING -> AlarmType.JOB_RECRUITMENT_END
            AlarmTargetType.VOLUNTEER_PROGRAM -> AlarmType.VOLUNTEER_RECRUITMENT_END
        }
        APPLICATION_START -> when (target) {
            AlarmTargetType.EVENT -> AlarmType.RECRUITMENT_START
            AlarmTargetType.JOB_POSTING -> AlarmType.JOB_RECRUITMENT_START
            AlarmTargetType.VOLUNTEER_PROGRAM -> AlarmType.VOLUNTEER_RECRUITMENT_START
        }
        DOCUMENT_RESULT -> AlarmType.JOB_DOCUMENT_RESULT
        INTERVIEW -> AlarmType.JOB_INTERVIEW
        FINAL_RESULT -> AlarmType.JOB_FINAL_RESULT
    }
}

/** 한 사용자에게 [at] 에 보낼 알림 하나 */
sealed interface PlannedAlarm {
    val userId: Long
    val target: DeadlineTarget
    val kind: DeadlineAlarmKind
    val at: LocalDateTime
    val type: AlarmType get() = kind.alarmTypeOf(target.type)
}

/** 북마크한 공고의 마감이나 접수 시작 */
data class BookmarkAlarm(
    val bookmark: BookmarkedDeadline,
    override val kind: DeadlineAlarmKind,
    override val at: LocalDateTime,
    /** 마감까지 남은 날. 접수 시작 알림이면 null */
    val daysBefore: Int? = null,
) : PlannedAlarm {
    override val userId: Long get() = bookmark.userId
    override val target: DeadlineTarget get() = bookmark.target
}

/** 지원한 곳의 발표나 면접 */
data class SelectionAlarm(
    override val userId: Long,
    override val target: DeadlineTarget,
    override val kind: DeadlineAlarmKind,
    override val at: LocalDateTime,
    val day: SelectionDay,
) : PlannedAlarm

/**
 * 북마크하거나 지원한 공고를 언제 알릴지 정한다. 회차마다 보내는 것과 "다음에 올 알림" 화면이 함께 써서 둘이 어긋나지 않는다.
 *
 * - 마감: 고른 날(7·3·1·0일 전)마다 고른 시각에. 당일 마감이 고른 시각과 같은 시이거나 더 이르면 알리지 않는다 (09:30 마감을 9시에 알리면 늦다).
 * - 접수 시작: 고른 시각과 상관없이 여는 날 아침 [MORNING_HOUR] 시에. 이미 연 공고를 뒤늦게 북마크했으면 알리지 않는다.
 * - 같은 공고를 여러 출처에서 북마크했으면 우선 출처 것으로 한 번만.
 * - 지원한 곳: 서류 발표와 최종 발표는 그날 아침 [MORNING_HOUR] 시에, 면접은 전날 저녁 [EVENING_HOUR] 시에.
 */
object DeadlineAlarmRules {

    const val MORNING_HOUR = 9
    const val EVENING_HOUR = 20

    /** 앞으로 올 것과 지난 것을 가리지 않고 모두 돌려준다 */
    fun plan(closing: Collection<BookmarkedDeadline>, opening: Collection<BookmarkedDeadline>): List<BookmarkAlarm> =
        onePerPosting(closing).flatMap(::deadlineAlarms) + onePerPosting(opening).mapNotNull(::openingAlarm)

    fun plan(applied: Collection<AppliedPosting>): List<SelectionAlarm> =
        applied.flatMap { posting -> SelectionStep.entries.mapNotNull { selectionAlarm(posting, it) } }

    /**
     * 같은 공고를 여러 출처에서 북마크했으면 우선 출처의 것만 남긴다.
     *
     * 출처마다 마감이 며칠 다를 수 있어 날짜로 묶지 않는다. 날짜로 묶으면 같은 공고의 "3일 전" 이 두 번 간다
     */
    fun onePerPosting(bookmarks: Collection<BookmarkedDeadline>): List<BookmarkedDeadline> =
        bookmarks.groupBy { it.userId to it.original }.values
            .map { copies -> copies.minWith(compareBy({ it.priority }, { it.target.id })) }

    private fun deadlineAlarms(bookmark: BookmarkedDeadline): List<BookmarkAlarm> {
        val closesAt = bookmark.closesAt ?: return emptyList()
        val hour = bookmark.preference.hour
        return bookmark.preference.daysBefore
            .filterNot { daysBefore -> daysBefore == 0 && !closesAt.isDateOnly() && closesAt.hour <= hour }
            .map { daysBefore ->
                val at = closesAt.toLocalDate().minusDays(daysBefore.toLong()).atTime(hour, 0)
                BookmarkAlarm(bookmark, DeadlineAlarmKind.DEADLINE, at, daysBefore)
            }
    }

    private fun openingAlarm(bookmark: BookmarkedDeadline): BookmarkAlarm? {
        val opensAt = bookmark.opensAt ?: return null
        val bookmarkedLate = bookmark.bookmarkedAt?.let { it >= opensAt } == true
        if (!bookmark.preference.applicationStart || bookmarkedLate) return null
        return BookmarkAlarm(bookmark, DeadlineAlarmKind.APPLICATION_START, opensAt.toLocalDate().atTime(MORNING_HOUR, 0))
    }

    private fun selectionAlarm(posting: AppliedPosting, step: SelectionStep): SelectionAlarm? {
        val day = posting.schedule[step] ?: return null
        val (kind, at) = when (step) {
            SelectionStep.DOCUMENT_RESULT -> DeadlineAlarmKind.DOCUMENT_RESULT to day.on.atTime(MORNING_HOUR, 0)
            SelectionStep.INTERVIEW -> DeadlineAlarmKind.INTERVIEW to day.on.minusDays(1).atTime(EVENING_HOUR, 0)
            SelectionStep.FINAL_RESULT -> DeadlineAlarmKind.FINAL_RESULT to day.on.atTime(MORNING_HOUR, 0)
        }
        return SelectionAlarm(posting.userId, DeadlineTarget(AlarmTargetType.JOB_POSTING, posting.jobPostingId), kind, at, day)
    }
}
