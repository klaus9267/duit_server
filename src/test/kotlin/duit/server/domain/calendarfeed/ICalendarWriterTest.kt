package duit.server.domain.calendarfeed

import duit.server.domain.calendarfeed.service.ICalendar
import duit.server.domain.calendarfeed.service.ICalendarEvent
import duit.server.domain.calendarfeed.service.ICalendarTime
import duit.server.domain.calendarfeed.service.ICalendarWriter
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("ICalendarWriter - 캘린더 앱이 받아 가는 글")
class ICalendarWriterTest {

    private val now = Instant.parse("2026-12-27T15:30:00Z")

    @Test
    fun `하루 종일, 시간에 맞춘 근무, 마감을 저마다의 모양으로 적는다`() {
        val calendar = ICalendar(
            "듀잇 근무",
            listOf(
                ICalendarEvent("uid-1", "오프", ICalendarTime.AllDay(LocalDate.of(2026, 12, 31))),
                ICalendarEvent("uid-2", "나이트", ICalendarTime.Hours(LocalDateTime.of(2026, 12, 31, 23, 0), LocalDateTime.of(2027, 1, 1, 7, 0))),
                ICalendarEvent("uid-3", "가람병원 채용 마감", ICalendarTime.Until(LocalDateTime.of(2027, 1, 14, 18, 0)), "신규 간호사"),
            ),
        )

        assertThat(ICalendarWriter.write(calendar, now)).isEqualTo(
            """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:-//DuIt//DuIt//KO
            CALSCALE:GREGORIAN
            METHOD:PUBLISH
            NAME:듀잇 근무
            X-WR-CALNAME:듀잇 근무
            X-WR-TIMEZONE:Asia/Seoul
            REFRESH-INTERVAL;VALUE=DURATION:PT6H
            X-PUBLISHED-TTL:PT6H
            BEGIN:VTIMEZONE
            TZID:Asia/Seoul
            BEGIN:STANDARD
            DTSTART:19700101T000000
            TZOFFSETFROM:+0900
            TZOFFSETTO:+0900
            TZNAME:KST
            END:STANDARD
            END:VTIMEZONE
            BEGIN:VEVENT
            UID:uid-1
            DTSTAMP:20261227T153000Z
            DTSTART;VALUE=DATE:20261231
            DTEND;VALUE=DATE:20270101
            SUMMARY:오프
            TRANSP:TRANSPARENT
            END:VEVENT
            BEGIN:VEVENT
            UID:uid-2
            DTSTAMP:20261227T153000Z
            DTSTART;TZID=Asia/Seoul:20261231T230000
            DTEND;TZID=Asia/Seoul:20270101T070000
            SUMMARY:나이트
            END:VEVENT
            BEGIN:VEVENT
            UID:uid-3
            DTSTAMP:20261227T153000Z
            DTSTART;TZID=Asia/Seoul:20270114T180000
            SUMMARY:가람병원 채용 마감
            DESCRIPTION:신규 간호사
            TRANSP:TRANSPARENT
            END:VEVENT
            END:VCALENDAR

            """.trimIndent().replace("\n", "\r\n")
        )
    }

    @Test
    fun `일정이 하나도 없어도 달력 안이 비지 않는다`() {
        assertThat(ICalendarWriter.write(ICalendar("듀잇 근무", emptyList()), now)).contains("BEGIN:VTIMEZONE").doesNotContain("VEVENT")
    }

    @Test
    fun `글에 든 기호와 줄바꿈이 다른 줄로 읽히지 않는다`() {
        assertThat(summaryOf("가람, 나래; 다온\\라온\r\nBEGIN:VEVENT\u0000끝\u0085END\u2028END")).isEqualTo("가람\\, 나래\\; 다온\\\\라온 BEGIN:VEVENT 끝 END END")
    }

    @Test
    fun `긴 줄은 75바이트 안에서 접고 글자를 자르지 않는다`() {
        listOf("가".repeat(200), "a".repeat(200), "é가😀a".repeat(40), "a" + "😀".repeat(60)).forEach { title ->
            val text = write(title)

            assertThat(text.split("\r\n")).allSatisfy { assertThat(it.toByteArray()).hasSizeLessThanOrEqualTo(75) }
            assertThat(text).doesNotContain("\uFFFD")
            assertThat(summaryOf(title)).isEqualTo(title)
        }
    }

    private fun write(title: String): String =
        ICalendarWriter.write(ICalendar("듀잇", listOf(ICalendarEvent("uid", title, ICalendarTime.AllDay(LocalDate.of(2026, 12, 31))))), now)

    private fun summaryOf(title: String): String =
        write(title).replace("\r\n ", "").lines().single { it.startsWith("SUMMARY:") }.removePrefix("SUMMARY:")
}
