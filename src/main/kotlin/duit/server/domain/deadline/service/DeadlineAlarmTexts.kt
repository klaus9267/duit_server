package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.common.extensions.ellipsize
import duit.server.domain.common.extensions.toKoreanText
import duit.server.domain.deadline.dto.DeadlineTargetLabel
import duit.server.domain.deadline.dto.deadlineEnd
import duit.server.domain.deadline.dto.isDateOnly
import duit.server.domain.job.entity.SelectionDay
import java.time.LocalDate
import java.time.LocalDateTime

/** 마감 알림과 지원한 곳의 알림에 쓰는 글. 알림함에 남기는 글과 푸시가 같다 */
object DeadlineAlarmTexts {

    /** 휴대폰 알림 한 줄에 들어가는 길이. 이름을 줄여 맞춘다 */
    const val TITLE_LENGTH = 40
    private const val DETAIL_LENGTH = 100
    private const val DIGEST_NAME_LENGTH = 30

    /** 급한 것부터: 마감이 가까운 순, 접수 시작은 그 뒤, 지원한 곳은 맨 뒤 */
    val BY_URGENCY: Comparator<PlannedAlarm> = compareBy(
        { it.kind },
        { (it as? BookmarkAlarm)?.daysBefore },
        { (it as? BookmarkAlarm)?.bookmark?.closesAt?.deadlineEnd() },
        { it.target.id },
    )

    fun title(alarm: PlannedAlarm, label: DeadlineTargetLabel, now: LocalDateTime): String {
        val news = when {
            alarm is BookmarkAlarm && alarm.kind == DeadlineAlarmKind.APPLICATION_START ->
                alarm.bookmark.opensAt?.takeIf { it > now }?.let { "오늘 ${clockText(it)}부터 접수해요" } ?: "접수가 시작됐어요"
            alarm is BookmarkAlarm && alarm.daysBefore == 0 -> "${jobPrefix(alarm)}오늘 마감"
            else -> summary(alarm)
        }
        return "${label.name.ellipsize(TITLE_LENGTH - news.length - 1)} $news"
    }

    fun body(alarm: PlannedAlarm, label: DeadlineTargetLabel): String {
        val detail = label.detail?.ellipsize(DETAIL_LENGTH)
        return when (alarm) {
            is BookmarkAlarm -> listOfNotNull(detail, alarm.bookmark.closesAt?.let(::closingText))
                .joinToString(" · ")
                .ifEmpty { "북마크한 ${noun(alarm.target.type)}예요" }
            is SelectionAlarm -> listOfNotNull(dayText(alarm.day), detail).joinToString(" · ")
        }
    }

    /** 이름 뒤에 붙는 짧은 설명: "채용 마감 3일 전", "마감 당일", "접수 시작", "서류 발표 날", "내일 면접" */
    fun summary(alarm: PlannedAlarm): String = when (alarm.kind) {
        DeadlineAlarmKind.DEADLINE -> "${jobPrefix(alarm)}마감 ${daysText((alarm as BookmarkAlarm).daysBefore!!)}"
        DeadlineAlarmKind.APPLICATION_START -> "접수 시작"
        DeadlineAlarmKind.DOCUMENT_RESULT -> "서류 발표 날"
        DeadlineAlarmKind.INTERVIEW -> "내일 면접"
        DeadlineAlarmKind.FINAL_RESULT -> "최종 발표 날"
    }

    fun digestTitle(alarms: Collection<BookmarkAlarm>): String =
        if (alarms.all { it.kind == DeadlineAlarmKind.DEADLINE }) "다가오는 마감 ${alarms.size}건"
        else "북마크한 소식 ${alarms.size}건"

    /** @param first 묶음을 대표하는 가장 급한 알림 */
    fun digestBody(first: BookmarkAlarm, label: DeadlineTargetLabel, others: Int): String {
        val news = when (first.daysBefore) {
            null -> summary(first)
            0 -> "오늘 마감"
            else -> daysText(first.daysBefore)
        }
        return "${label.name.ellipsize(DIGEST_NAME_LENGTH)} $news 외 ${others}건"
    }

    fun dateText(date: LocalDate): String = "${date.monthValue}월 ${date.dayOfMonth}일"

    /** "1월 14일", 며칠에 걸치면 "1월 14일~15일" */
    fun dayText(day: SelectionDay): String {
        val until = day.until ?: return dateText(day.on)
        return "${dateText(day.on)}~${if (until.month == day.on.month) "${until.dayOfMonth}일" else dateText(until)}"
    }

    /** "1월 14일까지", 시각을 알면 "1월 14일 18시까지" */
    fun closingText(closesAt: LocalDateTime): String {
        val date = dateText(closesAt.toLocalDate())
        return if (closesAt.isDateOnly()) "${date}까지" else "$date ${clockText(closesAt)}까지"
    }

    private fun clockText(at: LocalDateTime): String = at.toLocalTime().toKoreanText()

    private fun daysText(daysBefore: Int): String = when (daysBefore) {
        0 -> "당일"
        1 -> "하루 전"
        7 -> "일주일 전"
        else -> "${daysBefore}일 전"
    }

    /** 채용공고는 기관 이름으로 알리므로, 무엇의 마감인지 앞에 적는다 */
    private fun jobPrefix(alarm: PlannedAlarm): String = if (alarm.target.type == AlarmTargetType.JOB_POSTING) "채용 " else ""

    private fun noun(type: AlarmTargetType): String = when (type) {
        AlarmTargetType.EVENT -> "행사"
        AlarmTargetType.JOB_POSTING -> "채용공고"
        AlarmTargetType.VOLUNTEER_PROGRAM -> "봉사"
    }
}
