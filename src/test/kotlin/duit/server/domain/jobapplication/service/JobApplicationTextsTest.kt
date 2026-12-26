package duit.server.domain.jobapplication.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionStep
import duit.server.domain.jobapplication.entity.SelectionChange
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate

@DisplayName("JobApplicationTexts - 지원한 곳의 날짜가 바뀌었을 때의 글")
class JobApplicationTextsTest {

    private val posting = TestFixtures.jobPosting(title = "2027년 신규간호사 채용", companyName = "가람대학교병원")

    private fun day(month: Int, day: Int, until: LocalDate? = null) = SelectionDay(LocalDate.of(2027, month, day), until)

    private fun change(step: SelectionStep, mine: SelectionDay?, posted: SelectionDay, kept: Boolean = false) =
        SelectionChange(step, mine, posted, kept)

    private val announced = change(SelectionStep.DOCUMENT_RESULT, mine = null, posted = day(1, 8))
    private val moved = change(SelectionStep.INTERVIEW, mine = day(1, 12), posted = day(1, 14, LocalDate.of(2027, 1, 15)))
    private val kept = change(SelectionStep.INTERVIEW, mine = day(1, 12), posted = day(1, 14), kept = true)

    @Test
    fun `새로 나온 것, 바뀐 것, 직접 넣은 날짜와 다른 것을 나눠 적는다`() {
        assertThat(JobApplicationTexts.title(posting, listOf(announced))).isEqualTo("가람대학교병원 전형 일정이 나왔어요")
        assertThat(JobApplicationTexts.body(listOf(announced))).isEqualTo("서류 발표 1월 8일")

        assertThat(JobApplicationTexts.title(posting, listOf(moved))).isEqualTo("가람대학교병원 전형 일정이 바뀌었어요")
        assertThat(JobApplicationTexts.body(listOf(moved))).isEqualTo("면접 1월 12일 → 1월 14일~15일")

        assertThat(JobApplicationTexts.title(posting, listOf(kept))).isEqualTo("가람대학교병원 공고에 다른 날짜가 나왔어요")
        assertThat(JobApplicationTexts.body(listOf(kept))).isEqualTo("공고에는 면접 1월 14일, 직접 넣은 날짜는 1월 12일")
    }

    @Test
    fun `여럿이면 바뀌었다고 하고 차례로 적는다`() {
        assertThat(JobApplicationTexts.title(posting, listOf(announced, moved))).isEqualTo("가람대학교병원 전형 일정이 바뀌었어요")
        assertThat(JobApplicationTexts.title(posting, listOf(announced, kept))).isEqualTo("가람대학교병원 전형 일정이 바뀌었어요")
        assertThat(JobApplicationTexts.body(listOf(announced, moved))).isEqualTo("서류 발표 1월 8일 · 면접 1월 12일 → 1월 14일~15일")
    }

    @Test
    fun `기관 이름이 없으면 공고 제목을, 둘 다 없으면 지원한 곳이라고 적는다`() {
        val nameless = TestFixtures.jobPosting(title = "신규간호사 채용", companyName = " ")
        val unknown = TestFixtures.jobPosting(title = "", companyName = "")

        assertThat(JobApplicationTexts.title(nameless, listOf(announced))).isEqualTo("신규간호사 채용 전형 일정이 나왔어요")
        assertThat(JobApplicationTexts.title(unknown, listOf(announced))).isEqualTo("지원한 곳 전형 일정이 나왔어요")
    }

    @Test
    fun `이름이 길면 줄이고, 가장 긴 글도 알람에 들어간다`() {
        val long = TestFixtures.jobPosting(companyName = "가".repeat(200))
        val range = day(12, 28, LocalDate.of(2027, 1, 11))
        val longest = SelectionStep.entries.map { change(it, mine = range, posted = range, kept = true) }

        assertThat(JobApplicationTexts.title(long, longest)).hasSize(40).endsWith("… 공고에 다른 날짜가 나왔어요")
        assertThat(JobApplicationTexts.body(longest)).hasSizeLessThan(Alarm.BODY_LENGTH)
    }
}
