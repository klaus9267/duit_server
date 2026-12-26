package duit.server.domain.jobapplication.entity

import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionSchedule
import duit.server.domain.job.entity.SelectionStep
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate

@DisplayName("JobApplication - 공고의 날짜 따라가기")
class JobApplicationTest {

    private val jan8 = LocalDate.of(2027, 1, 8)
    private val jan12 = LocalDate.of(2027, 1, 12)
    private val jan14 = LocalDate.of(2027, 1, 14)
    private val jan15 = LocalDate.of(2027, 1, 15)

    private fun application(posting: SelectionSchedule? = null, detail: JobApplicationDetail = JobApplicationDetail()) =
        JobApplication(JobApplicationId(1L, 10L), TestFixtures.user(), posting, detail)

    /** 따라간 뒤에는 더 따라갈 것이 없어야 한다 */
    private fun JobApplication.followed(current: SelectionSchedule): List<SelectionChange> {
        val wasBehind = isBehind(current)
        val changes = follow(current)
        assertThat(isBehind(current)).isFalse()
        if (changes.isNotEmpty()) assertThat(wasBehind).isTrue()
        return changes
    }

    @Nested
    @DisplayName("공고에서 읽은 날짜")
    inner class FromPosting {

        @Test
        fun `공고에 새로 나온 날짜를 채운다`() {
            val application = application()

            val changes = application.followed(SelectionSchedule(documentResultOn = jan8, interviewOn = jan14, interviewUntil = jan15))

            assertThat(changes).containsExactly(
                SelectionChange(SelectionStep.DOCUMENT_RESULT, mine = null, posted = SelectionDay(jan8), kept = false),
                SelectionChange(SelectionStep.INTERVIEW, mine = null, posted = SelectionDay(jan14, jan15), kept = false),
            )
            assertThat(application.detail).isEqualTo(JobApplicationDetail(documentResultOn = jan8, interviewOn = jan14, interviewUntil = jan15))
        }

        @Test
        fun `공고에서 바뀐 날짜만 바꾼다`() {
            val before = SelectionSchedule(documentResultOn = jan8, interviewOn = jan12)
            val application = application(before, JobApplicationDetail(appliedOn = jan8, documentResultOn = jan8, interviewOn = jan12))

            val changes = application.followed(before.copy(interviewOn = jan14))

            assertThat(changes).containsExactly(
                SelectionChange(SelectionStep.INTERVIEW, mine = SelectionDay(jan12), posted = SelectionDay(jan14), kept = false)
            )
            assertThat(application.detail).isEqualTo(JobApplicationDetail(appliedOn = jan8, documentResultOn = jan8, interviewOn = jan14))
        }

        @Test
        fun `면접이 하루에서 이틀로 늘어도, 이틀에서 하루로 줄어도 바뀐 것이다`() {
            val oneDay = SelectionSchedule(interviewOn = jan14)
            val twoDays = oneDay.copy(interviewUntil = jan15)
            val application = application(oneDay, JobApplicationDetail(interviewOn = jan14))

            assertThat(application.followed(twoDays)).hasSize(1)
            assertThat(application.detail.interviewUntil).isEqualTo(jan15)
            assertThat(application.followed(oneDay)).hasSize(1)
            assertThat(application.detail.interviewUntil).isNull()
        }

        @Test
        fun `공고에서 날짜가 없어져도 그대로 두고, 같은 날짜가 다시 나와도 알릴 것이 없다`() {
            val posted = SelectionSchedule(documentResultOn = jan8, interviewOn = jan12)
            val application = application(posted, JobApplicationDetail(documentResultOn = jan8, interviewOn = jan12))

            assertThat(application.isBehind(SelectionSchedule(documentResultOn = jan8))).isFalse()
            assertThat(application.followed(SelectionSchedule(documentResultOn = jan8))).isEmpty()
            assertThat(application.detail.interviewOn).isEqualTo(jan12)
            assertThat(application.followed(posted)).isEmpty()
        }
    }

    @Nested
    @DisplayName("직접 넣은 날짜")
    inner class ByHand {

        @Test
        fun `공고에 다른 날짜가 나와도 덮지 않고 다르다고 한 번만 알린다`() {
            val application = application(detail = JobApplicationDetail(interviewOn = jan12, interviewManual = true))
            val current = SelectionSchedule(interviewOn = jan14)

            assertThat(application.followed(current)).containsExactly(
                SelectionChange(SelectionStep.INTERVIEW, mine = SelectionDay(jan12), posted = SelectionDay(jan14), kept = true)
            )
            assertThat(application.detail).isEqualTo(JobApplicationDetail(interviewOn = jan12, interviewManual = true))

            assertThat(application.followed(current)).isEmpty()
            // 공고가 또 바뀌면 다시 알린다
            assertThat(application.followed(current.copy(interviewOn = jan15))).hasSize(1)
        }

        @Test
        fun `공고에 적힌 날짜를 보고도 다르게 넣었으면 알리지 않는다`() {
            val posted = SelectionSchedule(interviewOn = jan12)
            val application = application(posted, JobApplicationDetail(interviewOn = jan14, interviewManual = true))

            assertThat(application.isBehind(posted)).isFalse()
            assertThat(application.followed(posted)).isEmpty()
            assertThat(application.detail.interviewOn).isEqualTo(jan14)
        }

        @Test
        fun `공고에 같은 날짜가 나오면 알릴 것이 없다`() {
            val application = application(detail = JobApplicationDetail(documentResultOn = jan8, documentResultManual = true))

            assertThat(application.followed(SelectionSchedule(documentResultOn = jan8))).isEmpty()
            assertThat(application.detail.documentResultManual).isTrue()
        }

        @Test
        fun `아직 모른다고 비워 둔 날짜는 공고에 새 날짜가 나오면 채운다`() {
            val posted = SelectionSchedule(finalResultOn = jan14)
            val application = application(posted, JobApplicationDetail(finalResultManual = true))

            // 공고에 이 날짜가 있는 것을 보고 비웠다
            assertThat(application.followed(posted)).isEmpty()
            assertThat(application.detail.finalResultOn).isNull()

            assertThat(application.followed(SelectionSchedule(finalResultOn = jan15))).containsExactly(
                SelectionChange(SelectionStep.FINAL_RESULT, mine = null, posted = SelectionDay(jan15), kept = false)
            )
            assertThat(application.detail).isEqualTo(JobApplicationDetail(finalResultOn = jan15))
        }
    }

    @Nested
    @DisplayName("받을 수 있는 값")
    inner class Validation {

        @ParameterizedTest(name = "{0} ~ {1}")
        @CsvSource("2027-01-14, 2027-01-15", "2027-01-14, 2027-01-28", "2000-01-01,", "2099-12-31,", ",")
        fun `면접이 며칠에 걸치면 2주까지 받는다`(on: LocalDate?, until: LocalDate?) {
            JobApplicationDetail(interviewOn = on, interviewUntil = until).requireValid()
        }

        @ParameterizedTest(name = "{0} ~ {1}")
        @CsvSource(
            "2027-01-14, 2027-01-14", "2027-01-14, 2027-01-13", "2027-01-14, 2027-01-29", ", 2027-01-14",
            "1999-12-31,", "2100-01-01,", "2099-12-31, 2100-01-01",
        )
        fun `첫날보다 뒤가 아닌 마지막 날과 터무니없는 해는 받지 않는다`(on: LocalDate?, until: LocalDate?) {
            assertThatIllegalArgumentException().isThrownBy { JobApplicationDetail(interviewOn = on, interviewUntil = until).requireValid() }
        }
    }
}
