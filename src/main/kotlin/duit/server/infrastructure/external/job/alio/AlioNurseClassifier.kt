package duit.server.infrastructure.external.job.alio

/**
 * 잡알리오 공고 중 간호사 채용 공고를 고른다. 잡알리오에는 간호사 직종 코드가 없고 NCS 대분류(보건.의료)만 있어
 * 제목과 신청자격 문장으로 판정한다.
 *
 * - 제목에 간호사·간호직·신규간호 등이 있으면 간호사 공고다. 간호조무사·간호업무보조·간호학과 같은 말은 먼저 지운다
 * - 제목에 없어도 신청자격에 간호사 면허가 필수인 직무가 있으면 간호사 공고다 (예: "[간호직(체외순환사)]", "- 일반간호사(임상시험센터)").
 *   우대 조건의 간호사 면허, 사회복지사·심리 자격 등과 나란히 놓인 대체 자격은 제외한다
 *
 * 기준은 2025-11 ~ 2026-11 잡알리오 공고 약 11,700건으로 확인했다.
 */
object AlioNurseClassifier {

    private val nonNurseTerms = Regex("""간호\s*조무\s*사?|간호\s*(?:업무\s*)?보조|간호\s*행정|간호\s*학과|간호\s*대학""")
    private val nurseTitle = Regex("""간호사|간호직|간호\s*\d\s*급|촉탁\s*간호|전담\s*간호|신규\s*간호""")
    private val nurseRequirement = Regex(
        """간호사\s*(?:면허|자격)|「간호법」에\s*따른\s*간호사|간호직|^\s*(?:[-·•○◦▪*]|\d+[.)]|[가-하][.)])\s*[^\s/:]*간호사"""
    )
    private val alternativeQualifications =
        Regex("""사회복지사|심리|산업위생|산업보건지도사|정신건강전문요원|중\s*(?:1개|하나|1가지)""")
    private val lineBreaks = Regex("""[\r\n]+""")
    private const val PREFERENCE_LOOKBEHIND = 60

    fun isNurseRecruitment(title: String?, qualification: String?): Boolean =
        nurseTitle.containsMatchIn(title.orEmpty().replace(nonNurseTerms, " ")) ||
            hasNurseRequirement(qualification)

    private fun hasNurseRequirement(qualification: String?): Boolean {
        val lines = qualification.orEmpty()
            .replace(nonNurseTerms, " ")
            .split(lineBreaks)
            .filter(String::isNotBlank)

        return lines.indices.any { index ->
            val line = lines[index]
            val match = nurseRequirement.find(line) ?: return@any false
            val textBefore = (lines.subList(maxOf(0, index - 2), index) + line.substring(0, match.range.first))
                .joinToString(" ")
            "우대" !in textBefore.takeLast(PREFERENCE_LOOKBEHIND) && !alternativeQualifications.containsMatchIn(line)
        }
    }
}
