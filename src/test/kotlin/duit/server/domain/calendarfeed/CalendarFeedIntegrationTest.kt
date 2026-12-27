package duit.server.domain.calendarfeed

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.calendarfeed.service.CalendarFeedService
import duit.server.domain.deadline.support.CommittedDeadlineData
import duit.server.domain.deadline.support.DeadlineFixtures
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.user.entity.AlarmSettings
import duit.server.domain.user.entity.User
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@DisplayName("/api/v1/calendar-feed - 캘린더 구독 주소")
class CalendarFeedIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var calendarFeedService: CalendarFeedService

    private var me: Long = 0

    @BeforeEach
    fun setUp() {
        me = createUser("나")
    }

    @Nested
    @DisplayName("주소")
    inner class Address {

        @Test
        fun `만들기 전에는 주소가 없고, 이름으로 쉬는 날까지 하루 종일 넣는 것이 처음 값이다`() {
            assertThat(getFeed()).isEqualTo(objectMapper.readTree("""{"url":null,"content":null,"nameStyle":"NAME","includesDaysOff":true,"timed":false}"""))
        }

        @Test
        fun `만든 주소는 적는 법을 바꿔도 그대로다`() {
            val opened = open()
            assertThat(opened["url"].textValue()).matches("http://localhost:8080/api/v1/calendar-feed/[A-Za-z0-9_-]{22}/duit\\.ics")

            val changed = open(nameStyle = "HOURS", includesDaysOff = false, timed = true)

            assertThat(changed["url"]).isEqualTo(opened["url"])
            assertThat(getFeed()).isEqualTo(changed)
            assertThat(changed.map(JsonNode::asText).drop(1)).containsExactly("DUTY", "HOURS", "false", "true")
        }

        @Test
        fun `근무를 넣던 주소를 마감으로 바꾸면 새 주소가 되고, 앞의 주소는 닫힌다`() {
            createDuties(me, LocalDate.now() to "D")
            val duties = open()

            val deadlines = open(content = "DEADLINE")

            assertThat(deadlines["url"]).isNotEqualTo(duties["url"])
            assertThat(getFeed()).isEqualTo(deadlines)
            assertThat(read(deadlines).name).isEqualTo("듀잇 마감")
            mockMvc.perform(get(duties.path())).andExpect(status().isNotFound)
        }

        @Test
        fun `로그인하지 않은 캘린더 앱이 어떤 글을 달라고 하든 달력을 준다`() {
            createDuties(me, LocalDate.now() to "D")
            val path = open().path()

            listOf("*/*", "text/calendar", "text/html,application/xhtml+xml").forEach { accept ->
                mockMvc.perform(get(path).header("Accept", accept))
                    .andExpect(status().isOk)
                    .andExpect(content().contentType("text/calendar;charset=UTF-8"))
                    .andExpect { assertThat(it.response.contentAsString).contains("SUMMARY:데이") }
            }
            mockMvc.perform(head(path)).andExpect(status().isOk).andExpect(content().contentType("text/calendar;charset=UTF-8"))
        }

        @Test
        fun `닫은 주소는 캘린더 앱에도 404 이고, 다시 만들면 새 주소가 된다`() {
            val old = open()

            repeat(2) { call(DELETE, FEED, me).andExpect(status().isNoContent) }

            assertThat(getFeed()["url"].isNull).isTrue()
            assertThat(open()["url"]).isNotEqualTo(old["url"])
            mockMvc.perform(get(old.path()).header("Accept", "text/calendar")).andExpect(status().isNotFound)
        }

        @Test
        fun `로그인하지 않으면 주소를 만들거나 바꿀 수 없다`() {
            call(GET, FEED, null).andExpect(status().isUnauthorized)
            call(PUT, FEED, null, OPTIONS).andExpect(status().isUnauthorized)
            call(DELETE, FEED, null).andExpect(status().isUnauthorized)
        }
    }

    @Nested
    @DisplayName("근무")
    inner class Duties {
        private val today = LocalDate.of(2026, 12, 27)

        @Test
        fun `지난달 1일부터 앞으로 1년의 근무를 하루에 하나씩 준다`() {
            createDuties(
                me, LocalDate.of(2026, 10, 31) to "D", LocalDate.of(2026, 11, 1) to "D", LocalDate.of(2026, 12, 31) to "N",
                LocalDate.of(2027, 12, 27) to "E", LocalDate.of(2027, 12, 28) to "D",
            )

            val calendar = read(open())

            assertThat(calendar.name).isEqualTo("듀잇 근무")
            assertThat(calendar.events.map { it["DTSTART;VALUE=DATE"] to it["SUMMARY"] })
                .containsExactly("20261101" to "데이", "20261231" to "나이트", "20271227" to "이브닝")
        }

        @ParameterizedTest
        @CsvSource("NAME, 나이트, 오전 교육, 오프, 휴가, 휴가(일부)", "LETTER, N, 교육, O, V, V", "HOURS, 23–07, 08:30–12:00, 오프, 휴가, 휴가(일부)")
        fun `고른 대로 적고, 어떤 휴가인지는 적지 않는다`(style: String, night: String, education: String, off: String, leave: String, halfDay: String) {
            createDutyType("ed1", DutyTypeDetail(letter = "교육", name = "오전 교육", kind = DutyKind.EDUCATION, startMinute = 510, endMinute = 720))
            createDuties(me, *listOf("N", "ed1", "O", "sk", "hf").mapIndexed { index, type -> today.plusDays(index.toLong()) to type }.toTypedArray())

            assertThat(read(open(nameStyle = style)).events.map { it["SUMMARY"] }).containsExactly(night, education, off, leave, halfDay)
        }

        @Test
        fun `쉬는 날을 빼도 대기와 뜻을 모르는 글자는 남는다`() {
            createDutyType("call", DutyTypeDetail(letter = "콜", name = "콜대기", kind = DutyKind.CALL))
            createDutyType("what", DutyTypeDetail(letter = "S", name = "S", kind = DutyKind.UNKNOWN))
            createDuties(me, *listOf("D", "O", "V", "call", "what").mapIndexed { index, type -> today.plusDays(index.toLong()) to type }.toTypedArray())

            assertThat(read(open(includesDaysOff = false)).events.map { it["SUMMARY"] }).containsExactly("데이", "콜대기", "S")
        }

        @Test
        fun `시간에 맞춰 넣으면 나이트는 다음 날 아침까지 한 덩어리이고, 시간이 없는 날은 하루 종일이다`() {
            createDuties(me, today to "D", today.plusDays(1) to "N", today.plusDays(2) to "O")

            val (day, night, off) = read(open(timed = true)).events

            assertThat(day.time()).isEqualTo("20261227T070000" to "20261227T150000")
            assertThat(night.time()).isEqualTo("20261228T230000" to "20261229T070000")
            assertThat(off["DTSTART;VALUE=DATE"] to off["DTEND;VALUE=DATE"]).isEqualTo("20261229" to "20261230")
            assertThat(listOf(day, night, off).map { it["TRANSP"] }).containsExactly(null, null, "TRANSPARENT")
        }

        @Test
        fun `다시 받아 가도 같은 날은 같은 일정이고, 두 사람의 같은 날은 다른 일정이다`() {
            val friend = createUser("친구")
            listOf(me, friend).forEach { createDuties(it, today to "D") }
            val feed = open()

            val uids = listOf(feed, feed, open(userId = friend)).map { read(it).events.single()["UID"] }

            assertThat(uids[0]).isEqualTo(uids[1]).isNotEqualTo(uids[2])
        }

        private fun createDutyType(id: String, detail: DutyTypeDetail) = transactionTemplate.executeWithoutResult {
            entityManager.persist(DutyType(DutyTypeId(me, id), entityManager.getReference(User::class.java, me), detail))
        }

        private fun Map<String, String>.time() = this["DTSTART;TZID=Asia/Seoul"] to this["DTEND;TZID=Asia/Seoul"]
    }

    @Nested
    @DisplayName("마감")
    inner class Deadlines {
        private val today = LocalDate.now()
        private val data by lazy { CommittedDeadlineData(entityManager, transactionTemplate) }
        private lateinit var student: User

        @BeforeEach
        fun createStudent() {
            student = data.user(AlarmSettings(push = false, bookmark = false, calendar = false))
        }

        @AfterEach
        fun deleteAll() = data.deleteAll()

        @Test
        fun `알림을 껐어도 북마크한 것의 남은 마감을 준다`() {
            bookmarkJob(closesOn = today.plusDays(3), company = "가람대학교병원", title = "신규 간호사 채용")
            data.bookmark(student, data.save(DeadlineFixtures.openEvent(data.host, title = "실습 특강", recruitmentEndAt = today.plusDays(5).atTime(18, 0))))
            data.bookmark(student, data.save(DeadlineFixtures.program(data.organization, title = "병동 봉사", recruitEndDate = today.plusDays(7))))
            bookmarkJob(closesOn = today.minusDays(1), company = "지난병원")

            val calendar = read(openDeadlines(), today)

            assertThat(calendar.name).isEqualTo("듀잇 마감")
            assertThat(calendar.events.map { it["SUMMARY"] }).containsExactly("가람대학교병원 채용 마감", "실습 특강 모집 마감", "병동 봉사 모집 마감")
            assertThat(calendar.events.map { it["DTSTART;VALUE=DATE"] }).isEqualTo(listOf(3L, 5L, 7L).map { DATE.format(today.plusDays(it)) })
            assertThat(calendar.events[0]["DESCRIPTION"]).startsWith("신규 간호사 채용 · ").endsWith("일까지")
            assertThat(calendar.events[1]["DESCRIPTION"]).endsWith(" 18시까지")
        }

        @Test
        fun `시간에 맞춰 넣으면 시각을 아는 마감만 그 시각에 넣는다`() {
            data.bookmark(student, data.save(DeadlineFixtures.openEvent(data.host, title = "실습 특강", recruitmentEndAt = today.plusDays(1).atTime(18, 0))))
            bookmarkJob(closesOn = today.plusDays(2), company = "가람대학교병원")

            val (event, job) = read(openDeadlines(timed = true), today).events

            assertThat(event["DTSTART;TZID=Asia/Seoul"]).isEqualTo("${DATE.format(today.plusDays(1))}T180000")
            assertThat(event.keys).noneMatch { it.startsWith("DTEND") }
            assertThat(job["DTSTART;VALUE=DATE"]).isEqualTo(DATE.format(today.plusDays(2)))
        }

        @Test
        fun `같은 공고를 두 출처에서 북마크했으면 한 번만 넣는다`() {
            val original = bookmarkJob(closesOn = today.plusDays(3), company = "가람대학교병원")
            bookmarkJob(closesOn = today.plusDays(4), company = "가람대학교병원", duplicateOf = original)

            assertThat(read(openDeadlines(), today).events).hasSize(1)
        }

        private fun openDeadlines(timed: Boolean = false): JsonNode = open(content = "DEADLINE", timed = timed, userId = student.id!!)

        private fun bookmarkJob(closesOn: LocalDate, company: String, title: String = "간호사 채용", duplicateOf: JobPosting? = null): JobPosting {
            val posting = TestFixtures.jobPosting(title = title, companyName = company, expiresAt = closesOn.atStartOfDay())
            posting.duplicateOfId = duplicateOf?.id
            return data.save(posting).also { data.bookmark(student, it) }
        }
    }

    private fun open(
        content: String = "DUTY",
        nameStyle: String = "NAME",
        includesDaysOff: Boolean = true,
        timed: Boolean = false,
        userId: Long = me,
    ): JsonNode {
        val body = mapOf("content" to content, "nameStyle" to nameStyle, "includesDaysOff" to includesDaysOff, "timed" to timed)
        return call(PUT, FEED, userId, body).andExpect(status().isOk).json()
    }

    private fun getFeed(): JsonNode = call(GET, FEED, me).andExpect(status().isOk).json()

    /** 캘린더 앱처럼 접힌 줄을 펴서 읽는다 */
    private fun read(feed: JsonNode, today: LocalDate = LocalDate.of(2026, 12, 27)): Calendar {
        val token = feed["url"].textValue().substringBeforeLast("/").substringAfterLast("/")
        val text = calendarFeedService.read(token, today).replace("\r\n ", "")
        fun properties(lines: String) = lines.trim().lines().associate { it.substringBefore(":").trim() to it.substringAfter(":").trim() }
        return Calendar(
            name = properties(text)["NAME"],
            events = text.split("BEGIN:VEVENT").drop(1).map { properties(it.substringBefore("END:VEVENT")) },
        )
    }

    private class Calendar(val name: String?, val events: List<Map<String, String>>)

    private fun JsonNode.path(): String = this["url"].textValue().substringAfter("http://localhost:8080")

    companion object {
        private const val FEED = "/api/v1/calendar-feed"
        private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
        private val OPTIONS = mapOf("content" to "DUTY", "nameStyle" to "NAME", "includesDaysOff" to true, "timed" to false)
    }
}
