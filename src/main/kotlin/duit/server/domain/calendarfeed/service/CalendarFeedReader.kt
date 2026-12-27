package duit.server.domain.calendarfeed.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.calendarfeed.entity.CalendarFeed
import duit.server.domain.calendarfeed.entity.CalendarFeedContent
import duit.server.domain.calendarfeed.entity.DutyNameStyle
import duit.server.domain.deadline.dto.BookmarkedDeadline
import duit.server.domain.deadline.dto.DeadlineTargetLabel
import duit.server.domain.deadline.dto.isDateOnly
import duit.server.domain.deadline.repository.DeadlineAlarmQueryRepository
import duit.server.domain.deadline.service.DeadlineAlarmRules
import duit.server.domain.deadline.service.DeadlineAlarmTexts
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.service.DutyAccess
import duit.server.domain.duty.service.SharedDuty
import duit.server.domain.duty.service.SharedDutyReader
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** 구독 주소로 내보낼 일정을 모은다. 주소는 가족에게 줄 수도 있으므로 근무는 남에게 보여 줄 때와 같은 것만 넣는다 ([SharedDutyReader]) */
@Component
class CalendarFeedReader(
    private val sharedDutyReader: SharedDutyReader,
    private val deadlineAlarmQueryRepository: DeadlineAlarmQueryRepository,
) {

    fun read(feed: CalendarFeed, today: LocalDate): ICalendar = when (feed.content) {
        CalendarFeedContent.DUTY -> ICalendar("듀잇 근무", duties(feed, today))
        CalendarFeedContent.DEADLINE -> ICalendar("듀잇 마감", deadlines(feed, today))
    }

    /** 지난달부터 준다. 이번 달부터 주면 1일이 되는 순간 어젯밤에 들어간 나이트가 캘린더에서 사라진다 */
    private fun duties(feed: CalendarFeed, today: LocalDate): List<ICalendarEvent> {
        val userId = feed.userId!!
        val access = DutyAccess(userId, DutySharing(daysOff = feed.includesDaysOff))
        val from = YearMonth.from(today).minusMonths(1).atDay(1)
        return sharedDutyReader.read(listOf(access), from, to = today.plusYears(1)).getValue(userId).duties
            .flatMap { (duty, dates) -> dates.map { it to duty } }
            .sortedBy { (date, _) -> date }
            .map { (date, duty) ->
                ICalendarEvent(feed.uidOf(date), title = duty.title(feed.nameStyle), time = duty.hoursOn(date).takeIf { feed.timed } ?: ICalendarTime.AllDay(date))
            }
    }

    private fun SharedDuty.title(style: DutyNameStyle): String = when {
        kind == DutyKind.OFF -> if (style == DutyNameStyle.LETTER) "O" else "오프"
        kind == DutyKind.LEAVE -> if (style == DutyNameStyle.LETTER) "V" else if (partial) "휴가(일부)" else "휴가"
        style == DutyNameStyle.LETTER -> letter.orEmpty()
        style == DutyNameStyle.HOURS -> hoursText() ?: name.orEmpty()
        else -> name.orEmpty()
    }

    /** "23–07". 정각이 아니면 "06:30–15:00" */
    private fun SharedDuty.hoursText(): String? {
        val times = listOf(startMinute ?: return null, endMinute ?: return null)
        val onTheHour = times.all { it % 60 == 0 }
        return times.joinToString("–") { if (onTheHour) "%02d".format(it / 60) else "%02d:%02d".format(it / 60, it % 60) }
    }

    /** 나이트도 한 덩어리로 넣는다. 끝나는 시각이 시작보다 이르면 다음 날이다 */
    private fun SharedDuty.hoursOn(date: LocalDate): ICalendarTime.Hours? {
        val start = startMinute ?: return null
        val end = endMinute ?: return null
        val endsOn = if (end > start) date else date.plusDays(1)
        return ICalendarTime.Hours(date.atTime(start / 60, start % 60), endsOn.atTime(end / 60, end % 60))
    }

    private fun deadlines(feed: CalendarFeed, today: LocalDate): List<ICalendarEvent> {
        val bookmarks = DeadlineAlarmRules.onePerPosting(deadlineAlarmQueryRepository.findBookmarkedClosingOf(feed.userId!!, today))
        val labels = deadlineAlarmQueryRepository.findLabels(bookmarks.map(BookmarkedDeadline::target))
        return bookmarks.sortedBy(BookmarkedDeadline::closesAt).mapNotNull { bookmark ->
            labels[bookmark.target]?.let { bookmark.toEvent(feed, it) }
        }
    }

    private fun BookmarkedDeadline.toEvent(feed: CalendarFeed, label: DeadlineTargetLabel): ICalendarEvent? {
        val closesAt = closesAt ?: return null
        return ICalendarEvent(
            uid = feed.uidOf(target),
            title = "${label.name} ${if (target.type == AlarmTargetType.JOB_POSTING) "채용 마감" else "모집 마감"}",
            time = if (feed.timed && !closesAt.isDateOnly()) ICalendarTime.Until(closesAt) else ICalendarTime.AllDay(closesAt.toLocalDate()),
            description = listOfNotNull(label.detail, DeadlineAlarmTexts.closingText(closesAt)).joinToString(" · "),
        )
    }

    /** 두 사람의 주소를 한 캘린더 앱에 넣어도 일정이 섞이지 않게 주소마다 다르다 */
    private fun CalendarFeed.uidOf(key: Any): String = UUID.nameUUIDFromBytes("$token $key".toByteArray()).toString()
}
