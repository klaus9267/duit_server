package duit.server.domain.jobapplication.support

import duit.server.domain.job.entity.JobPosting
import duit.server.support.fixture.TestFixtures
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 공고 글에 전형 일정을 적는 흔한 모양 */
object SelectionNotices {

    private val WRITTEN_DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd")

    fun of(documentResultOn: LocalDate? = null, interviewOn: LocalDate? = null, finalResultOn: LocalDate? = null): String = listOfNotNull(
        documentResultOn?.let { "서류전형 합격자 발표 : ${WRITTEN_DATE.format(it)}" },
        interviewOn?.let { "면접심사 : ${WRITTEN_DATE.format(it)}" },
        finalResultOn?.let { "최종합격자 발표 : ${WRITTEN_DATE.format(it)}" },
    ).joinToString("\n")

    /** [closesOn] 에 마감하고 [notice] 를 적은 공고 */
    fun posting(
        notice: String? = null,
        closesOn: LocalDate = LocalDate.now(),
        companyName: String = "가람대학교병원",
        isActive: Boolean = true,
    ): JobPosting = TestFixtures.jobPosting(
        title = "2027년 신규간호사 채용",
        companyName = companyName,
        expiresAt = closesOn.atStartOfDay(),
        isActive = isActive,
        etcHopeCont = notice,
    )
}
