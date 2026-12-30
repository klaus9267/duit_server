package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobCareer
import java.time.LocalDate

/**
 * 공고가 아직 일해 보지 않은 간호사에게 하는 말: 신규를 받는지, 졸업 전에도 지원할 수 있는지, 몇 년도 졸업생을 뽑는지.
 * 앱의 `job_newcomers.dart` 와 `job_filter_matcher.dart` 의 경력 조건을 옮겼다. 졸업 연도는 오늘 날짜에 따라 지난 것이 된다.
 */
internal class NewcomerTerms private constructor(
    private val careerText: String,
    private val career: CareerTerms?,
    private val careerOtherwise: String?,
    /** 말하지 않거나 두 가지로 말하면 null */
    private val takesNewcomers: Boolean?,
    private val takesGraduates: Boolean?,
    private val takesLicensed: Boolean,
    /** 뽑는 졸업생의 연도. 2027 은 2027년 2월 졸업생 */
    private val classOf: Int?,
    private val isInDoubt: Boolean,
    private val today: LocalDate,
) {
    /** 지난 졸업 연도의 공고인지 */
    private val isPast: Boolean =
        classOf != null && (classOf < today.year || takesGraduates != null && classOf < currentClass(today))

    /** 이 공고를 지원할 수 있는 사람으로 거를 때 드는 구간. 하나도 없을 수 있다 */
    val careers: Set<JobCareer>
        get() = buildSet {
            if (takesGraduates != false && takesNewcomers != false && !isPast) add(JobCareer.GRADUATE)
            if (takesNewcomers != false && !(isPast && takesGraduates == true && !takesLicensed)) add(JobCareer.ENTRY)
            if (asksFor(0, 3)) add(JobCareer.ONE_TO_THREE)
            if (asksFor(3, 5)) add(JobCareer.THREE_TO_FIVE)
            if (asksFor(5, 10)) add(JobCareer.FIVE_TO_TEN)
            if (asksFor(10, Int.MAX_VALUE)) add(JobCareer.TEN_PLUS)
        }

    private val years: List<Int> = careerLength.findAll("$careerText ${career?.length.orEmpty()} ${careerOtherwise.orEmpty()}")
        // "3개월 이상" 은 1년이 안 된다
        .map { it.group(1)?.toInt() ?: 0 }
        .toList()

    private fun asksFor(atLeast: Int, under: Int): Boolean =
        if (years.isEmpty()) {
            // 기간을 적지 않은 경력은 어느 연차든 될 수 있다
            isInDoubt || takesNewcomers == false || career?.kind == CareerKind.EXPERIENCED || career?.kind == CareerKind.BOTH
        } else {
            years.any { it in atLeast until under }
        }

    companion object {
        private val careerLength = appRegex("""(?<!\d)(?:(\d{1,2})\s*년(?:\s*\d{1,2}\s*개월)?|\d{1,2}\s*개월)""")

        /** 지금 첫 직장을 찾는 졸업생의 연도. 간호대생은 1월에 국가시험을 보고 2월에 졸업한다 */
        private fun currentClass(today: LocalDate): Int = if (today.monthValue >= 3) today.year + 1 else today.year

        fun read(
            rawTitle: String,
            careerText: String,
            requirements: CareerRequirements,
            relatedJobs: String,
            certificate: String,
            duties: String,
            otherPreference: String,
            note: String,
            today: LocalDate,
        ): NewcomerTerms {
            val title = JobText.clean(rawTitle)
            val career = requirements.career
            var classOf: Int? = null
            var welcomes = false
            var refuses = false
            for (text in listOf(title, relatedJobs, certificate, duties, otherPreference, note)) {
                for (match in graduating.findAll(text)) {
                    if (isForOthers(text, match)) continue
                    if (isRefused(text, match)) {
                        refuses = true
                    } else {
                        welcomes = true
                        classOf = later(classOf, yearBefore(text, match.start, reach = 24, today))
                    }
                }
            }

            val inTitle = newNurse.find(title)
            val namesNewNurse = inTitle != null || newNurse.found(relatedJobs)
            // 자격 글은 작년 것을 베낀 것일 수 있고, 제목은 올린 해를 적기도 한다: 2027년 졸업생을 뽑는 "2026년 하반기 신규간호사"
            inTitle?.let { classOf = later(classOf, yearBefore(title, it.start, reach = 40, today)) }

            val asksForCareer = experienced.found(title) && !notOnlyExperienced.found(title)
            val isInDoubt = requirements.otherwise != null ||
                asksForCareer && career?.takesNewcomers == true ||
                welcomes && refuses ||
                welcomes && career != null && !career.takesNewcomers
            return NewcomerTerms(
                careerText = careerText,
                career = career,
                careerOtherwise = requirements.otherwise,
                takesNewcomers = when {
                    isInDoubt -> null
                    career != null -> career.takesNewcomers
                    namesNewNurse || welcomes -> true
                    asksForCareer -> false
                    else -> null
                },
                takesGraduates = if (welcomes == refuses) null else welcomes,
                takesLicensed = licensed.found(certificate),
                classOf = classOf,
                isInDoubt = isInDoubt,
                today = today,
            )
        }

        /** "졸업예정자", "졸업(예정)자", "면허 소지자 또는 취득 예정자", "국가시험 응시대상자". 낼 서류인 "졸업(예정)증명서" 는 아니다 */
        private val graduating = appRegex(
            """졸업\s*\(?\s*예정(?!\s*\)?\s*(?:증명|확인|서))|""" +
                """(?<=간호사\s{0,9}면허[^\n;]{0,16})취득\s*\(?\s*예정|""" +
                """(?:국가\s*(?:시험|고시)|국시)\s*(?:응시|합격)\s*\(?\s*(?:대상|예정)""",
        )

        private fun later(one: Int?, other: Int?): Int? = if (one == null || other != null && other > one) other else one

        private fun isRefused(text: String, match: MatchResult): Boolean =
            refusal.found(text.substring(match.end)) || refusalAhead.found(text.substring(0, match.start))

        /** "(졸업예정자는 제외)", "졸업예정자(2027.2.)는 지원할 수 없음". "졸업예정자는 국시 불합격 시 입사 불가" 는 아니다 */
        private val refusal = appRegex(
            """^(?:(?!가능|포함|환영|우대|한정|또는|및|합격|취득|면허|기\s*졸업|아닌|""" +
                """외[\s는에]|로서|중\s|(?<!응)시\s|[;,\n]|(?<=[가-힣])\.\s).){0,24}?""" +
                """(?:제외|불가|제한(?!\s*이?\s*없)|수\s*(?:는\s*)?없|안\s*[됨됩돼되]|""" +
                """(?:받|채용하|모집하|선발하)지\s*않)""",
        )

        /** "지원 제외 대상: 휴학생, 졸업예정자" */
        private val refusalAhead =
            appRegex("""(?:제외|불가)\s*(?:대상)?\s*자?\s*[:：](?:(?!가능|환영|우대|자격)[^\n])*$""")

        /** 함께 뽑는 다른 직종·학위의 졸업예정자인지: "보건학, 행정학 학사학위 소지자(졸업예정자 포함)" */
        private fun isForOthers(text: String, match: MatchResult): Boolean {
            val line = text.linesOf(match)
            return higherDegree.found(line) || otherField.found(line) && !nursing.found(line)
        }

        private val higherDegree = appRegex("석사|박사")
        private val otherField =
            appRegex("""(?:보건|행정|통계|경영|복지|병리|방사선|치료|영양|약|전산|컴퓨터|공)학|조무사""")
        private val nursing = appRegex("간호(?!조무)")

        /** "신규간호사", "신규(공채) 간호사", "신규 및 경력직 간호사", "졸업예정 간호사". 다른 병원을 기다리는 "웨이팅 신규간호사" 는 아니다 */
        private val newNurse = appRegex(
            """(?<!웨이팅\s{0,9}(?:중인\s{0,9})?)""" +
                """(?:신규|신입|신졸|졸업\s*\(?\s*예정\s*\)?\s*자?)\s*\)?\s*""" +
                """(?:\(\s*공\s*(?:채|개\s*채용)\s*\)\s*|""" +
                """(?:[,·/&+]|및|또는|와)?\s*\(?\s*경력(?:직|자)?\s*\)?\s*)?간호사|""" +
                """간호사\s*\(\s*(?:신규|신입)""",
        )
        private val experienced = appRegex("""경력(?:직|자|\s*간호사|\s*\d)|유경험자""")
        private val notOnlyExperienced = appRegex("신규|신입|신졸|무관|초보|우대|단절")
        private val licensed = appRegex("""면허증?\s*(?:소지|취득자|보유)|기\s*졸업""")

        /** [end] 앞 [reach] 글자 안에서 마지막으로 말한 연도 */
        private fun yearBefore(text: String, end: Int, reach: Int, today: LocalDate): Int? = year.findAll(text)
            .takeWhile { it.end <= end }
            .filter { end - it.end <= reach }
            .map { it.group(1)?.toInt() ?: (2000 + it.group(2)!!.toInt()) }
            .lastOrNull { it in 2010..currentClass(today) + 1 }

        /** "2027", "27년". "15년 이상", "15년차" 의 15년은 아니다 */
        private val year = appRegex(
            """(?<![\d.])(20\d\d)(?!\d)|(?<![\d.])(\d\d)(?=\s*년(?!\s*(?:이상|이하|미만|차|제|간)))""",
        )
    }
}
