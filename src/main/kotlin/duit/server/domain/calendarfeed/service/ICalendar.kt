package duit.server.domain.calendarfeed.service

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** 캘린더 앱에 보이는 달력 하나 */
data class ICalendar(val name: String, val events: List<ICalendarEvent>)

data class ICalendarEvent(
    /** 다음에 받아 갔을 때 같은 일정인지 알아보는 값 */
    val uid: String,
    val title: String,
    val time: ICalendarTime,
    val description: String? = null,
)

sealed interface ICalendarTime {
    data class AllDay(val date: LocalDate) : ICalendarTime

    data class Hours(val from: LocalDateTime, val to: LocalDateTime) : ICalendarTime

    /** 이 시각까지인 마감 */
    data class Until(val at: LocalDateTime) : ICalendarTime
}

/**
 * 캘린더 앱이 받아 가는 글(iCalendar, RFC 5545)을 쓴다. 시각은 모두 한국 시각이다.
 *
 * 줄은 CRLF 로 끝나고 75바이트를 넘으면 접는다. 글에 든 `\` `;` `,` 앞에는 `\` 를 붙인다.
 */
object ICalendarWriter {
    private const val ZONE = "Asia/Seoul"
    private const val LINE_BYTES = 75
    private const val LINE_END = "\r\n"

    /** 앱에게 권하는, 다시 받아 갈 때까지의 시간. 하루에 한두 번만 받아 가는 앱이 많다 */
    private const val REFRESH_INTERVAL = "PT6H"

    private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /** 제어 문자와, 앱에 따라 줄바꿈으로 읽는 글자 */
    private val CONTROL_CHARACTERS = Regex("[\\p{Cc}\\p{Zl}\\p{Zp}]+")
    private val SPECIAL_CHARACTERS = Regex("[\\\\;,]")

    fun write(calendar: ICalendar, now: Instant = Instant.now()): String = buildString {
        val stamp = "${DATE_TIME.format(now.atOffset(ZoneOffset.UTC))}Z"
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//DuIt//DuIt//KO")
        line("CALSCALE:GREGORIAN")
        line("METHOD:PUBLISH")
        // 이름과 다시 받아 갈 때는 앱마다 읽는 칸이 다르다. 표준(RFC 7986)과 그 전부터 쓰던 것을 함께 적는다
        line("NAME:${escape(calendar.name)}")
        line("X-WR-CALNAME:${escape(calendar.name)}")
        line("X-WR-TIMEZONE:$ZONE")
        line("REFRESH-INTERVAL;VALUE=DURATION:$REFRESH_INTERVAL")
        line("X-PUBLISHED-TTL:$REFRESH_INTERVAL")
        timeZone()
        calendar.events.forEach { event(it, stamp) }
        line("END:VCALENDAR")
    }

    /** 일정이 하나도 없는 달력도 이것이 있어 올바른 글이 된다. 달력에는 무엇이든 하나는 들어 있어야 한다 */
    private fun StringBuilder.timeZone() {
        line("BEGIN:VTIMEZONE")
        line("TZID:$ZONE")
        line("BEGIN:STANDARD")
        line("DTSTART:19700101T000000")
        line("TZOFFSETFROM:+0900")
        line("TZOFFSETTO:+0900")
        line("TZNAME:KST")
        line("END:STANDARD")
        line("END:VTIMEZONE")
    }

    private fun StringBuilder.event(event: ICalendarEvent, stamp: String) {
        line("BEGIN:VEVENT")
        line("UID:${event.uid}")
        line("DTSTAMP:$stamp")
        time(event.time)
        line("SUMMARY:${escape(event.title)}")
        event.description?.let { line("DESCRIPTION:${escape(it)}") }
        // 근무하는 시간만 바쁜 시간이다. 쉬는 날이나 마감 때문에 하루가 통째로 바쁜 것으로 보이지 않게 한다
        if (event.time !is ICalendarTime.Hours) line("TRANSP:TRANSPARENT")
        line("END:VEVENT")
    }

    private fun StringBuilder.time(time: ICalendarTime) = when (time) {
        is ICalendarTime.AllDay -> {
            line("DTSTART;VALUE=DATE:${DATE.format(time.date)}")
            line("DTEND;VALUE=DATE:${DATE.format(time.date.plusDays(1))}")
        }
        is ICalendarTime.Hours -> {
            line("DTSTART;TZID=$ZONE:${DATE_TIME.format(time.from)}")
            line("DTEND;TZID=$ZONE:${DATE_TIME.format(time.to)}")
        }
        is ICalendarTime.Until -> line("DTSTART;TZID=$ZONE:${DATE_TIME.format(time.at)}")
    }

    private fun escape(text: String): String = text.replace(CONTROL_CHARACTERS, " ").replace(SPECIAL_CHARACTERS) { "\\${it.value}" }

    /** 접은 줄은 빈칸으로 시작한다. 글자 중간에서 자르지 않는다 */
    private fun StringBuilder.line(text: String) {
        var bytes = 0
        text.codePoints().forEach { character ->
            val size = utf8Size(character)
            if (bytes + size > LINE_BYTES) {
                append(LINE_END).append(' ')
                bytes = 1
            }
            appendCodePoint(character)
            bytes += size
        }
        append(LINE_END)
    }

    private fun utf8Size(character: Int): Int = when {
        character < 0x80 -> 1
        character < 0x800 -> 2
        character < 0x10000 -> 3
        else -> 4
    }
}
