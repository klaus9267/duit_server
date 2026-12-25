package duit.server.domain.job.reading

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.JobShiftTime.DAY
import duit.server.domain.job.entity.JobShiftTime.EVENING
import duit.server.domain.job.entity.JobShiftTime.NIGHT
import duit.server.domain.job.entity.JobTraits
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.SoftAssertions
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@DisplayName("JobTraitReader 단위 테스트")
class JobTraitReaderTest {

    private val today = LocalDate.of(2026, 12, 22)

    private fun read(today: LocalDate = this.today, posting: JobPosting.() -> Unit): JobTraits =
        JobTraitReader.read(JobPosting(wantedAuthNo = "K1").apply(posting), today)

    private fun JobTraits.careers(): Set<JobCareer> = JobCareer.entries.filterTo(mutableSetOf()) { careerBits and it.bit != 0 }

    private fun JobTraits.fits(vararg shifts: JobShiftTime): Boolean = shiftBits and JobShiftTime.choiceBit(shifts.toList()) != 0

    private val anyYears = setOf(JobCareer.ONE_TO_THREE, JobCareer.THREE_TO_FIVE, JobCareer.FIVE_TO_TEN, JobCareer.TEN_PLUS)
    private val newcomers = setOf(JobCareer.GRADUATE, JobCareer.ENTRY)

    /** 앱의 규칙 테스트가 쓰는 글과, 그 글을 앱의 코드(duty-it develop 768816f)가 읽은 답. 규칙을 고치면 앱에서 다시 뽑는다 */
    @Test
    fun `앱과 똑같이 읽는다`() {
        val lines = javaClass.getResource("/job/job-traits.jsonl")!!.readText().lines().filter(String::isNotBlank)
        assertThat(lines).hasSizeGreaterThan(300)

        SoftAssertions.assertSoftly { softly ->
            lines.map(ObjectMapper()::readTree).forEach { case ->
                val traits = read { fill(case["posting"]) }
                val expected = case["expected"]
                softly.assertThat(
                    Triple(
                        traits.facilityType.name,
                        traits.careers().map(JobCareer::name),
                        shiftChoices.filter { traits.fits(*it.toTypedArray()) }.map { it.joinToString("+") },
                    )
                ).describedAs(case["posting"].toString()).isEqualTo(
                    Triple(expected["facilityType"].asText(), expected["careers"].map(JsonNode::asText), expected["shifts"].map(JsonNode::asText))
                )
            }
        }
    }

    private val shiftChoices = (1..7).map { mask -> JobShiftTime.entries.filter { mask and (1 shl it.ordinal) != 0 } }

    private fun JobPosting.fill(node: JsonNode) {
        fun text(key: String): String? = node.path(key).takeIf(JsonNode::isTextual)?.asText()
        wantedTitle = text("wantedTitle")
        relJobsNm = text("relJobsNm")
        jobCont = text("jobCont")
        salTpNm = text("salTpNm")
        enterTpNm = text("enterTpNm")
        forLang = text("forLang")
        major = text("major")
        certificate = text("certificate")
        compAbl = text("compAbl")
        pfCond = text("pfCond")
        etcPfCond = text("etcPfCond")
        etcHopeCont = text("etcHopeCont")
        workdayWorkhrCont = text("workdayWorkhrCont")
        etcWelfare = text("etcWelfare")
        node.path("company").takeIf(JsonNode::isObject)?.let { company ->
            changeCompany(
                Company(corpNm = company.path("corpNm").takeIf(JsonNode::isTextual)?.asText()).apply {
                    indTpCdNm = company.path("indTpCdNm").takeIf(JsonNode::isTextual)?.asText()
                }
            )
        }
    }

    @Test
    fun `회사 이름과 업종으로 기관 종류를 가린다`() {
        fun of(company: String, industry: String? = null) =
            read { changeCompany(Company(corpNm = company).apply { indTpCdNm = industry }) }.facilityType

        assertThat(of("서울중앙의원")).isEqualTo(FacilityType.HOSPITAL)
        assertThat(of("한마음요양병원")).isEqualTo(FacilityType.CARE_HOSPITAL)
        assertThat(of("한마음실버케어")).isEqualTo(FacilityType.CARE_FACILITY)
        assertThat(of("한마음", "노인 요양 복지시설 운영업")).isEqualTo(FacilityType.CARE_FACILITY)
        assertThat(of("한마음동물병원")).isEqualTo(FacilityType.OTHER)
    }

    @Test
    fun `경력이 필요하면 예비·신규에서 빠지고 요구하는 연차의 구간에 든다`() {
        assertThat(read { enterTpNm = "경력 (최소3년) 필수" }.careers()).containsExactly(JobCareer.THREE_TO_FIVE)
        assertThat(read { enterTpNm = "신입" }.careers()).isEqualTo(newcomers)
        assertThat(read { enterTpNm = "관계없음" }.careers()).isEqualTo(newcomers)
    }

    @Test
    fun `적지 않은 것은 넓게 본다`() {
        assertThat(read { wantedTitle = "병동 간호사 모집" }.careers()).describedAs("신입을 받는지 적지 않았다").isEqualTo(newcomers)
        assertThat(read { enterTpNm = "경력" }.careers()).describedAs("연차를 적지 않았다").isEqualTo(anyYears)
    }

    @Test
    fun `졸업예정자를 받지 않으면 예비 간호사에서만 빠진다`() {
        val traits = read {
            enterTpNm = "신입"
            certificate = "간호사 면허 소지자 (졸업예정자 제외)"
        }
        assertThat(traits.careers()).containsExactly(JobCareer.ENTRY)
    }

    @Test
    fun `졸업 연도는 날짜가 지나면 지난 것이 된다`() {
        val posting: JobPosting.() -> Unit = {
            enterTpNm = "신입"
            certificate = "2027년 2월 졸업예정자"
        }
        assertThat(read(LocalDate.of(2027, 2, 28), posting).careers()).isEqualTo(newcomers)
        assertThat(read(LocalDate.of(2027, 3, 1), posting).careers()).isEmpty()
    }

    @Test
    fun `고른 근무만으로 일할 자리가 있는지 본다`() {
        val threeShifts = read { workdayWorkhrCont = "3교대" }
        assertThat(threeShifts.fits(DAY, EVENING)).isFalse()
        assertThat(threeShifts.fits(DAY, EVENING, NIGHT)).isTrue()

        val nights = read { wantedTitle = "병동 나이트 전담 간호사" }
        assertThat(nights.fits(NIGHT)).isTrue()
        assertThat(nights.fits(DAY, EVENING)).isFalse()

        val either = read { workdayWorkhrCont = "3교대 또는 상근" }
        assertThat(either.fits(DAY)).describedAs("상근 자리가 있다").isTrue()
        assertThat(either.fits(NIGHT)).isFalse()
    }

    @Test
    fun `근무를 알 수 없으면 무엇을 골라도 빠진다`() {
        assertThat(read { wantedTitle = "간호사 모집" }.shiftBits).isZero()
        assertThat(read { workdayWorkhrCont = "협의" }.shiftBits).isZero()
    }

    @Test
    fun `이상하게 긴 글도 오래 붙잡거나 스택을 넘기지 않는다`() {
        val reading = FutureTask {
            listOf("\n", "가", "- ", "1) ", "경력 ", "월~", "오전 ", "오전 9:00~").forEach { token ->
                read {
                    jobCont = token.repeat(20_000)
                    certificate = token.repeat(20_000)
                    workdayWorkhrCont = token.repeat(20_000)
                }
            }
        }
        // 스택 기본값은 환경마다 다르다 (리눅스 x64 1MB, ARM 2MB). 어디서 돌려도 넘치는 글을 잡도록 작게 정한다
        Thread(null, reading, "small-stack", 512 * 1024).apply { isDaemon = true }.start()
        reading.get(20, TimeUnit.SECONDS)
    }
}
