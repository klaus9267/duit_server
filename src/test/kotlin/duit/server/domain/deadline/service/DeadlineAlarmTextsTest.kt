package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.deadline.dto.BookmarkedDeadline
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.dto.DeadlineTargetLabel
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.job.entity.SelectionDay
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("DeadlineAlarmTexts - 마감 알림 문구")
class DeadlineAlarmTextsTest {

    private val now = LocalDateTime.of(2026, 12, 27, 9, 0, 3)
    private val hospital = DeadlineTargetLabel(name = "가람대학교병원", detail = "2027년 상반기 신규간호사 채용")
    private val seminar = DeadlineTargetLabel(name = "중환자간호 실무 세미나", detail = "가람간호학회")

    private fun alarm(
        type: AlarmTargetType,
        daysBefore: Int? = null,
        closesAt: LocalDateTime? = LocalDateTime.of(2026, 12, 30, 0, 0),
        opensAt: LocalDateTime? = null,
        id: Long = 1L,
    ) = BookmarkAlarm(
        bookmark = BookmarkedDeadline(
            userId = 1L,
            target = DeadlineTarget(type, id),
            original = DeadlineTarget(type, id),
            priority = 0,
            closesAt = closesAt,
            opensAt = opensAt,
            bookmarkedAt = null,
            preference = DeadlineAlarmPreference.DEFAULT,
        ),
        kind = if (daysBefore == null) DeadlineAlarmKind.APPLICATION_START else DeadlineAlarmKind.DEADLINE,
        at = now,
        daysBefore = daysBefore,
    )

    private fun applied(kind: DeadlineAlarmKind, day: SelectionDay) =
        SelectionAlarm(userId = 1L, target = DeadlineTarget(AlarmTargetType.JOB_POSTING, 1L), kind = kind, at = now, day = day)

    @ParameterizedTest(name = "{0}일 전 → {1} / {2}")
    @CsvSource(
        "7, 가람대학교병원 채용 마감 일주일 전, 중환자간호 실무 세미나 마감 일주일 전",
        "3, 가람대학교병원 채용 마감 3일 전, 중환자간호 실무 세미나 마감 3일 전",
        "1, 가람대학교병원 채용 마감 하루 전, 중환자간호 실무 세미나 마감 하루 전",
        "0, 가람대학교병원 채용 오늘 마감, 중환자간호 실무 세미나 오늘 마감",
    )
    fun `제목은 이름과 마감까지 남은 날이다`(daysBefore: Int, job: String, event: String) {
        assertThat(DeadlineAlarmTexts.title(alarm(AlarmTargetType.JOB_POSTING, daysBefore), hospital, now)).isEqualTo(job)
        assertThat(DeadlineAlarmTexts.title(alarm(AlarmTargetType.EVENT, daysBefore), seminar, now)).isEqualTo(event)
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(
        "2026-12-30T00:00, 12월 30일까지",
        "2026-12-30T18:00, 12월 30일 18시까지",
        "2026-12-30T23:59, 12월 30일 23시 59분까지",
    )
    fun `내용은 공고 제목이나 기관과 마감이다`(closesAt: LocalDateTime, closing: String) {
        assertThat(DeadlineAlarmTexts.body(alarm(AlarmTargetType.JOB_POSTING, 3, closesAt), hospital))
            .isEqualTo("2027년 상반기 신규간호사 채용 · $closing")
    }

    @Test
    fun `마감도 기관도 모르면 북마크한 공고라고만 적는다`() {
        val unknown = seminar.copy(detail = null)

        assertThat(DeadlineAlarmTexts.body(alarm(AlarmTargetType.EVENT, closesAt = null), unknown)).isEqualTo("북마크한 행사예요")
        assertThat(DeadlineAlarmTexts.body(alarm(AlarmTargetType.JOB_POSTING, closesAt = null), unknown)).isEqualTo("북마크한 채용공고예요")
        assertThat(DeadlineAlarmTexts.body(alarm(AlarmTargetType.VOLUNTEER_PROGRAM, closesAt = null), unknown)).isEqualTo("북마크한 봉사예요")
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(
        "2026-12-27T00:00, 가람대학교병원 접수가 시작됐어요",
        "2026-12-27T06:00, 가람대학교병원 접수가 시작됐어요",
        "2026-12-27T09:00, 가람대학교병원 접수가 시작됐어요",
        "2026-12-27T10:00, 가람대학교병원 오늘 10시부터 접수해요",
        "2026-12-27T13:30, 가람대학교병원 오늘 13시 30분부터 접수해요",
    )
    fun `접수 시작은 이미 열었는지, 몇 시에 여는지 알린다`(opensAt: LocalDateTime, title: String) {
        assertThat(DeadlineAlarmTexts.title(alarm(AlarmTargetType.JOB_POSTING, opensAt = opensAt), hospital, now)).isEqualTo(title)
    }

    @Test
    fun `이름이 길면 40자 안으로 줄이고 남은 날은 그대로 둔다`() {
        val long = seminar.copy(name = "가".repeat(200), detail = "나".repeat(200))

        val title = DeadlineAlarmTexts.title(alarm(AlarmTargetType.EVENT, 3), long, now)
        assertThat(title).hasSize(40).endsWith("… 마감 3일 전")
        assertThat(DeadlineAlarmTexts.body(alarm(AlarmTargetType.EVENT, 3), long)).hasSizeLessThan(130).endsWith("… · 12월 30일까지")
    }

    @Test
    fun `묶음은 마감만 있을 때와 접수 시작이 섞였을 때의 제목이 다르다`() {
        val closing = listOf(alarm(AlarmTargetType.JOB_POSTING, 1), alarm(AlarmTargetType.EVENT, 3), alarm(AlarmTargetType.EVENT, 0))
        val opening = alarm(AlarmTargetType.JOB_POSTING, opensAt = now)

        assertThat(DeadlineAlarmTexts.digestTitle(closing)).isEqualTo("다가오는 마감 3건")
        assertThat(DeadlineAlarmTexts.digestTitle(closing.take(2) + opening)).isEqualTo("북마크한 소식 3건")
        assertThat(DeadlineAlarmTexts.digestBody(closing[0], hospital, others = 2)).isEqualTo("가람대학교병원 하루 전 외 2건")
        assertThat(DeadlineAlarmTexts.digestBody(closing[2], seminar, others = 2)).isEqualTo("중환자간호 실무 세미나 오늘 마감 외 2건")
        assertThat(DeadlineAlarmTexts.digestBody(opening, hospital, others = 1)).isEqualTo("가람대학교병원 접수 시작 외 1건")
    }

    @ParameterizedTest(name = "{0} → {1} / {2}")
    @CsvSource(
        "DOCUMENT_RESULT, 가람대학교병원 서류 발표 날, 서류 발표 날",
        "INTERVIEW, 가람대학교병원 내일 면접, 내일 면접",
        "FINAL_RESULT, 가람대학교병원 최종 발표 날, 최종 발표 날",
    )
    fun `지원한 곳은 무슨 날인지와 날짜, 공고 제목을 적는다`(kind: DeadlineAlarmKind, title: String, summary: String) {
        val alarm = applied(kind, SelectionDay(LocalDate.of(2027, 1, 8)))

        assertThat(DeadlineAlarmTexts.title(alarm, hospital, now)).isEqualTo(title)
        assertThat(DeadlineAlarmTexts.summary(alarm)).isEqualTo(summary)
        assertThat(DeadlineAlarmTexts.body(alarm, hospital)).isEqualTo("1월 8일 · 2027년 상반기 신규간호사 채용")
        assertThat(DeadlineAlarmTexts.body(alarm, hospital.copy(detail = null))).isEqualTo("1월 8일")
    }

    @ParameterizedTest(name = "{0} ~ {1} → {2}")
    @CsvSource(
        "2027-01-14, , 1월 14일",
        "2027-01-14, 2027-01-15, 1월 14일~15일",
        "2027-01-30, 2027-02-02, 1월 30일~2월 2일",
        "2026-12-31, 2027-01-02, 12월 31일~1월 2일",
    )
    fun `며칠에 걸친 면접은 마지막 날까지 적는다`(on: LocalDate, until: LocalDate?, expected: String) {
        assertThat(DeadlineAlarmTexts.dayText(SelectionDay(on, until))).isEqualTo(expected)
    }

    @Test
    fun `마감이 가까운 것이 급하고, 접수 시작은 그 뒤다`() {
        val opening = alarm(AlarmTargetType.EVENT, opensAt = now, id = 1L)
        val threeDays = alarm(AlarmTargetType.EVENT, 3, id = 2L)
        val today = alarm(AlarmTargetType.EVENT, 0, closesAt = LocalDateTime.of(2026, 12, 27, 18, 0), id = 3L)
        val todayEarlier = alarm(AlarmTargetType.EVENT, 0, closesAt = LocalDateTime.of(2026, 12, 27, 15, 0), id = 4L)
        // 날짜만 아는 마감은 그날 하루 종일이다
        val allDay = alarm(AlarmTargetType.JOB_POSTING, 0, closesAt = LocalDateTime.of(2026, 12, 27, 0, 0), id = 5L)

        assertThat(listOf(opening, threeDays, allDay, today, todayEarlier).sortedWith(DeadlineAlarmTexts.BY_URGENCY))
            .containsExactly(todayEarlier, today, allDay, threeDays, opening)
    }

    @Test
    fun `다음에 올 알림의 설명`() {
        assertThat(DeadlineAlarmTexts.summary(alarm(AlarmTargetType.JOB_POSTING, 3))).isEqualTo("채용 마감 3일 전")
        assertThat(DeadlineAlarmTexts.summary(alarm(AlarmTargetType.EVENT, 0))).isEqualTo("마감 당일")
        assertThat(DeadlineAlarmTexts.summary(alarm(AlarmTargetType.VOLUNTEER_PROGRAM, 1))).isEqualTo("마감 하루 전")
        assertThat(DeadlineAlarmTexts.summary(alarm(AlarmTargetType.JOB_POSTING, opensAt = now))).isEqualTo("접수 시작")
    }
}
