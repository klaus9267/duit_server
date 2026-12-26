package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.JobTraits
import java.time.LocalDate
import kotlin.reflect.KMutableProperty1

/**
 * 공고 글을 읽어 기관 종류·받는 경력·근무를 정한다. 앱이 카드와 상세에 보여 주는 말과 필터 결과가 어긋나지 않도록
 * 앱(duty-it)의 규칙을 그대로 옮겼다. 규칙을 고칠 때는 앱의 `facility_type`, `job_newcomers`, `job_requirements`,
 * `job_work_hours`, `job_roster` 도 함께 고친다.
 */
object JobTraitReader {

    /**
     * 칸마다 읽는 글자 수. 규칙이 정규식이라 글이 길면 시간이 길이의 제곱으로 늘어, 이상한 글 하나가 동기화를 붙잡지 않게 자른다.
     * 2026-12-24 진행 중인 공고 934건에서 가장 긴 칸은 1,851자다
     */
    private const val READ_LIMIT = 3_000

    /** 받는 경력을 정할 때 읽는 칸. 규칙이 새 칸을 보게 되면 여기에도 더한다 (공고가 바뀌었는지 견줄 때 쓴다) */
    val CAREER_TEXTS: List<KMutableProperty1<JobPosting, String?>> = listOf(
        JobPosting::wantedTitle,
        JobPosting::relJobsNm,
        JobPosting::jobCont,
        JobPosting::enterTpNm,
        JobPosting::forLang,
        JobPosting::major,
        JobPosting::certificate,
        JobPosting::compAbl,
        JobPosting::pfCond,
        JobPosting::etcPfCond,
        JobPosting::etcHopeCont,
    )

    fun read(posting: JobPosting, today: LocalDate): JobTraits {
        val title = decodeEntities(posting.wantedTitle.text()).appTrim()
        val duties = decodeEntities(posting.jobCont.text())
        val careerText = posting.enterTpNm.text()
        val certificate = posting.certificate.text()
        val otherPreference = posting.etcPfCond.text()
        val note = posting.etcHopeCont.text()

        val requirements = CareerRequirements.parse(
            career = careerText,
            certificate = certificate,
            major = posting.major.text(),
            language = posting.forLang.text(),
            computer = posting.compAbl.text(),
            preference = posting.pfCond.text(),
            otherPreference = otherPreference,
            duties = duties,
        )
        val newcomers = NewcomerTerms.read(
            rawTitle = title,
            careerText = careerText,
            requirements = requirements,
            relatedJobs = posting.relJobsNm.text(),
            certificate = certificate,
            duties = duties,
            otherPreference = otherPreference,
            note = note,
            today = today,
        )
        val hours = WorkHours.read(
            raw = posting.workdayWorkhrCont.text(),
            title = title,
            duties = duties,
            alsoTyped = listOf(posting.salTpNm.text(), certificate, otherPreference, posting.etcWelfare.text(), note)
                .joinToString("\n"),
        )
        return JobTraits(
            facilityType = FacilityTypeReader.read(
                company = posting.company?.corpNm.orEmpty().appTrim(),
                title = title,
                industry = posting.company?.indTpCdNm.orEmpty(),
            ),
            careerBits = JobCareer.bitsOf(newcomers.careers),
            shiftBits = JobShiftTime.bitsOf(hours.jobs),
        )
    }

    private fun String?.text(): String = orEmpty().take(READ_LIMIT)

    private val entity = Regex("&(?:#(\\d+)|#[xX]([0-9a-fA-F]+)|([a-zA-Z]+));")
    private val named = mapOf("amp" to "&", "apos" to "'", "gt" to ">", "lt" to "<", "nbsp" to " ", "quot" to "\"")

    private fun decodeEntities(text: String): String =
        if ('&' !in text) {
            text
        } else {
            entity.replace(text) { match ->
                val code = match.group(1)?.toIntOrNull() ?: match.group(2)?.toIntOrNull(16)
                when {
                    code != null -> if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else match.value
                    else -> match.group(3)?.let { named[it] ?: named[it.lowercase()] } ?: match.value
                }
            }
        }
}
