package duit.server.domain.subscription.service.matcher

import java.text.Normalizer

/**
 * 구독 키워드 매칭 규칙. 행사·채용 키워드 구독이 같은 규칙을 쓴다.
 *
 * - 대소문자, 띄어쓰기, 문장부호는 보지 않는다: "중환자 실" = "중환자실", "icu" = "ICU", "(주)한빛" = "주한빛"
 * - 키워드를 띄어쓰기로 나눈 단어가 모두 대상 필드 어딘가에 있으면 일치한다 (AND):
 *   "서울 간호사" → 근무지역이 서울이고 제목에 간호사가 들어간 공고
 * - 단어 하나는 필드 하나 안에서 찾는다. 필드를 이어 붙이면 경계를 넘어 엉뚱한 단어가 생기기 때문이다
 *
 * 앱(NotificationSummary)이 알림 사유를 다시 계산할 때도 이 규칙을 따른다.
 */
object KeywordMatcher {

    /** 비교용 형태: 호환 문자 정규화(NFKC) → 소문자 → 글자·숫자만 */
    fun normalize(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
        return buildString(folded.length) {
            folded.codePoints()
                .filter(Character::isLetterOrDigit)
                .forEach(::appendCodePoint)
        }
    }

    /** 키워드를 비교용 단어로 나눈다. 글자·숫자가 없는 조각은 버린다 */
    fun tokens(keyword: String): List<String> =
        keyword.split(WHITESPACE).map(::normalize).filter(String::isNotEmpty).distinct()

    /** 이미 [normalize] 한 필드들에 [tokens] 가 모두 들어 있는지 */
    fun matches(tokens: List<String>, normalizedFields: List<String>): Boolean =
        tokens.isNotEmpty() && tokens.all { token -> normalizedFields.any { it.contains(token) } }

    fun matches(keyword: String, fields: List<String?>): Boolean =
        matches(tokens(keyword), fields.mapNotNull { it?.let(::normalize) })

    /**
     * 저장할 키워드 형태: 앞뒤 공백을 지우고 연속 공백을 하나로 줄인다.
     * 비교는 [tokens] 로 하므로 여기서는 사용자가 쓴 글자를 그대로 둔다.
     */
    fun clean(keyword: String): String = keyword.trim().replace(WHITESPACE, " ")

    /** 같은 단어 묶음이면 같은 구독이다: "간호사 서울" = "서울  간호사" */
    fun identity(keyword: String): Set<String> = tokens(keyword).toSet()

    private val WHITESPACE = Regex("\\s+")
}
