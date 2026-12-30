package duit.server.domain.job.service

import duit.server.domain.job.dto.JobDeadline
import duit.server.domain.job.dto.JobDeadlineChange
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@DisplayName("JobPostingChangeDetector - 북마크한 사람에게 알릴 만큼 공고가 바뀌었는지")
class JobPostingChangeDetectorTest {

    private val today = LocalDate.of(2026, 12, 27)
    private val closingDay = LocalDate.of(2026, 12, 30)

    private val detail = JobPostingWork24Detail(
        wantedTitle = "병동 간호사 모집",
        jobCont = "3교대 병동 간호",
        receiptCloseDt = "20261230",
        expiresAt = closingDay.atStartOfDay(),
        enterTpNm = "신입",
        eduNm = "대졸(2~3년)",
        certificate = "간호사 면허증",
    )

    private fun closingOn(date: LocalDate?) = detail.copy(
        receiptCloseDt = date?.format(DateTimeFormatter.BASIC_ISO_DATE),
        expiresAt = date?.atStartOfDay(),
    )

    private fun closingWith(text: String?) = detail.copy(receiptCloseDt = text, expiresAt = null)

    private fun detect(
        before: JobPostingWork24Detail,
        after: JobPostingWork24Detail,
        sourceType: SourceType = SourceType.WORK24,
    ): JobPostingChange? {
        val posting = JobPosting(id = 1L, wantedAuthNo = "K1", sourceType = sourceType).apply { updateWork24Detail(before) }
        return JobPostingChangeDetector.detect(posting, after, today)
    }

    private fun fixed(date: LocalDate) = JobDeadline(CloseType.FIXED, date)

    @Test
    fun `그대로면 바뀌지 않은 것이다`() {
        assertThat(detect(detail, detail.copy())).isNull()
    }

    @Test
    fun `마감·자격과 상관없는 내용만 바뀌면 알리지 않는다`() {
        val edited = detail.copy(salTpNm = "연봉", workRegion = "서울특별시 종로구", workdayWorkhrCont = "주 40시간", wantedTitle = "병동 간호사 모집 공고")

        assertThat(detect(detail, edited)).isNull()
    }

    @Nested
    @DisplayName("마감")
    inner class Deadline {

        @Test
        fun `정해진 날이 다른 날로 바뀌었다`() {
            val extended = LocalDate.of(2027, 1, 6)

            assertThat(detect(detail, closingOn(extended)))
                .isEqualTo(JobPostingChange(1L, JobDeadlineChange(fixed(closingDay), fixed(extended)), requirementsChanged = false))
            assertThat(detect(detail, closingOn(today))?.deadline?.after).isEqualTo(fixed(today))
        }

        @Test
        fun `같은 날의 시각만 바뀌면 알리지 않는다`() {
            assertThat(detect(detail, detail.copy(expiresAt = closingDay.atTime(18, 0)))).isNull()
        }

        @Test
        fun `채용시까지와 정해진 날 사이에서 바뀌었다`() {
            val onHire = JobDeadline(CloseType.ON_HIRE, null)

            assertThat(detect(detail, closingWith("채용시까지"))?.deadline).isEqualTo(JobDeadlineChange(fixed(closingDay), onHire))
            assertThat(detect(closingWith("채용시까지  26-12-30"), detail)?.deadline).isEqualTo(JobDeadlineChange(onHire, fixed(closingDay)))
        }

        @Test
        fun `모르던 마감이 생기거나 알던 마감을 모르게 된 것은 알리지 않는다`() {
            assertThat(detect(closingWith(null), detail)).isNull()
            assertThat(detect(detail, closingWith(null))).isNull()
            assertThat(detect(closingWith("공고문 참조"), detail)).isNull()
            assertThat(detect(detail, closingWith("공고문 참조"))).isNull()
        }

        @Test
        fun `상시 채용과 오간 것은 알리지 않는다`() {
            assertThat(detect(closingWith("상시"), detail)).isNull()
            assertThat(detect(detail, closingWith("상시"))).isNull()
        }

        @Test
        fun `이미 지난 날로 바뀐 것은 알리지 않는다`() {
            assertThat(detect(detail, closingOn(today.minusDays(1)))).isNull()
        }
    }

    @Nested
    @DisplayName("지원 자격")
    inner class Requirements {

        private val changed = JobPostingChange(1L, deadline = null, requirementsChanged = true)

        @Test
        fun `받는 경력이 바뀌었다`() {
            assertThat(detect(detail, detail.copy(enterTpNm = "경력 (최소3년) 필수"))).isEqualTo(changed)
        }

        @Test
        fun `경력을 다르게 적었어도 받는 경력이 같으면 바뀐 것이 아니다`() {
            assertThat(detect(detail.copy(enterTpNm = "경력 (최소3년) 필수"), detail.copy(enterTpNm = "경력(최소 3년)필수"))).isNull()
        }

        @Test
        fun `학력이나 자격면허가 바뀌었다`() {
            assertThat(detect(detail, detail.copy(eduNm = "대졸(4년)"))).isEqualTo(changed)
            assertThat(detect(detail, detail.copy(certificate = "간호사 면허증, BLS Provider"))).isEqualTo(changed)
        }

        @Test
        fun `공백·문장부호·대소문자·순서만 바뀌면 알리지 않는다`() {
            val before = detail.copy(eduNm = "대졸(2~3년), 대졸(4년)", certificate = "간호사 면허증, BLS Provider")

            assertThat(detect(before, before.copy(eduNm = "대졸(4년),대졸(2∼3년)"))).isNull()
            assertThat(detect(before, before.copy(certificate = "간호사면허증 · bls  provider"))).isNull()
        }

        @Test
        fun `한쪽이 비어 있으면 바뀐 것으로 보지 않는다`() {
            val empty = detail.copy(enterTpNm = null, eduNm = " ", certificate = null)

            assertThat(detect(empty, detail)).isNull()
            assertThat(detect(detail, empty)).isNull()
        }

        @Test
        fun `병원 공고의 자격 요건은 간추린 글이라 말이 달라져도 알리지 않고, 받는 경력으로만 견준다`() {
            val reworded = detail.copy(certificate = "간호사 면허 소지자 (필수)")

            assertThat(detect(detail, reworded, SourceType.HOSPITAL)).isNull()
            assertThat(detect(detail, reworded, SourceType.ALIO)).isEqualTo(changed)
            assertThat(detect(detail, reworded.copy(enterTpNm = "경력 3년 이상"), SourceType.HOSPITAL)).isEqualTo(changed)
        }
    }

    @Test
    fun `마감과 자격이 함께 바뀌면 한 번에 알린다`() {
        val extended = LocalDate.of(2027, 1, 6)

        assertThat(detect(detail, closingOn(extended).copy(eduNm = "대졸(4년)")))
            .isEqualTo(JobPostingChange(1L, JobDeadlineChange(fixed(closingDay), fixed(extended)), requirementsChanged = true))
    }

    @Test
    fun `견줄 때 저장해 둔 공고를 고치지 않는다`() {
        val posting = JobPosting(id = 1L, wantedAuthNo = "K1").apply { updateWork24Detail(detail) }

        JobPostingChangeDetector.detect(posting, closingOn(null).copy(enterTpNm = "경력", eduNm = "고졸"), today)

        assertThat(posting.expiresAt).isEqualTo(detail.expiresAt)
        assertThat(posting.enterTpNm).isEqualTo("신입")
        assertThat(posting.eduNm).isEqualTo(detail.eduNm)
    }
}
