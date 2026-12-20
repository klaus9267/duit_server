package duit.server.domain.volunteer.service.classify

import duit.server.domain.volunteer.entity.VolunteerSource
import java.security.MessageDigest

/**
 * 봉사 공고 텍스트 정규화. 회차 묶기와 중복 찾기, AI 요약 재사용의 키를 만든다.
 *
 * - [titleKey]: 회차 표현(연·월·일, 시각, 요일, n차, 오전반, 방학)과 괄호, 흔한 말(모집, 봉사자)을 지운 제목.
 *   같은 봉사의 회차와 다른 출처에 올린 같은 공고가 같은 값이 된다.
 * - [organizationKey]: 법인 접두어, 앞 괄호("(사)", "(재)"), 띄어쓰기, 기호를 지운 기관명.
 *   뒤 괄호는 지점·시설 이름이라 남긴다 ("다함께돌봄센터(범어)", "천안시다함께돌봄센터(15호점)" 은 서로 다른 곳).
 * - [seriesKey]: 출처 + 등록 기관 + [titleKey]. 같은 출처에서 같은 값이면 한 카드다.
 * - [contentKey]: AI 요약 재사용 키. 기관 + 제목 키 + 회차 표현을 지운 본문.
 * - [addressKey]: 도로명 + 건물번호 ("달서로224-5"). 기관 이름이 다른 두 출처의 같은 공고를 찾는다.
 */
object VolunteerText {
    private val BRACKETS = Regex("""\[[^]]*]|\([^)]*\)|<[^>]*>|【[^】]*】|「[^」]*」""")
    private val LEADING_BRACKETS = Regex("""^\s*(?:(?:${BRACKETS.pattern})\s*)+""")
    private val SESSION_PATTERNS = listOf(
        Regex("""\d{2,4}\s*년(도)?"""),
        Regex("""\d{1,2}\s*월"""),
        Regex("""\d{1,2}\s*일"""),
        Regex("""\d{1,2}\s*[/.]\s*\d{1,2}"""),
        Regex("""\d{1,2}\s*[:시]\s*\d{0,2}\s*분?"""),
        Regex("""[~\-–]\s*\d+"""),
        Regex("""[월화수목금토일]\s*요일"""),
        Regex("""(?<![가-힣])[월화수목금토일]요?\s*(반|조|팀)(?![가-힣])"""),
        Regex("""(?<![가-힣])[월화수목금토일](?![가-힣])"""),
        Regex("""(토요|일요)(?=\s|반|조|봉사)"""),
        Regex("""(오전|오후|저녁|야간|주말|평일|주간)\s*(반|조|팀)?"""),
        Regex("""(?<![A-Za-z])[A-Z]\s*조"""),
        Regex("""\d+\s*(차|회|기|주차|회차)"""),
        Regex("""(상|하)\s*반기"""),
        Regex("""[12]\s*학기"""),
        Regex("""(겨울|여름)\s*방학"""),
        Regex("""동계|하계|춘계|추계"""),
    )
    /** 봉사 공고마다 붙는 낱말. "안내" 는 "모집 안내" 일 때만 지운다 ("외래 안내" 와 "외래 접수" 는 다른 봉사다) */
    private val COMMON_WORDS = Regex(
        """자원\s*봉사자|봉사자|자원\s*봉사|봉사\s*활동|봉사|(모집|참여|신청)\s*안내|모집|공고|신청|참여자|참가자|함께\s*할|구합니다|합니다|찾습니다"""
    )
    private val NON_LETTERS = Regex("""[^가-힣A-Za-z]""")
    private const val MIN_CORE_TITLE = 4

    private val LEADING_NUMBER = Regex("""^\s*\d+\s*[.)]\s*""")
    private val LEGAL_PREFIX = Regex("""^(의료법인|사회복지법인|재단법인|사단법인|학교법인|특수법인|비영리법인)""")
    private val FOUNDATION_PREFIX = Regex("""^[가-힣]{1,8}의료재단(?=[가-힣]{2,})""")
    private val HOSPITAL_FOUNDATION_PREFIX = Regex("""^[가-힣]{1,10}(재단|법인)(?=[가-힣]*병원)""")
    private val ORGANIZATION_NOISE = Regex("""[^가-힣A-Za-z0-9]""")
    private val BRANCH = Regex("""(\d+)\s?호점""")
    private val ROAD_ADDRESS = Regex("""([가-힣0-9]+(?:로|길)(?:\s?\d+번?[가-힣]?길)?)\s?(\d+(?:-\d+)?)(?![\dA-Za-z가-힣])""")
    private val NUMERIC_ENTITY = Regex("""&#(\d+);""")
    private val EMAIL = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

    fun titleKey(title: String): String {
        val withoutSessions = SESSION_PATTERNS.fold(BRACKETS.replace(title, " ")) { text, pattern -> pattern.replace(text, " ") }
        val full = NON_LETTERS.replace(withoutSessions, "").lowercase()
        val core = NON_LETTERS.replace(COMMON_WORDS.replace(withoutSessions, " "), "").lowercase()
        return (core.takeIf { it.length >= MIN_CORE_TITLE } ?: full.ifEmpty { NON_LETTERS.replace(title, "").lowercase() })
            .take(KEY_LENGTH)
    }

    fun organizationKey(name: String): String {
        val numbered = LEADING_NUMBER.replace(name, "")
        var key = ORGANIZATION_NOISE.replace(LEADING_BRACKETS.replace(numbered, "").ifBlank { numbered }, "")
        repeat(2) { key = LEGAL_PREFIX.replace(key, "") }
        key = FOUNDATION_PREFIX.replace(key, "")
        key = HOSPITAL_FOUNDATION_PREFIX.replace(key, "")
        key = key.replace("대학교병원", "대병원").replace("대학병원", "대병원").replace("대학교", "대")
        if (key.startsWith("서울특별시")) key = "서울시" + key.removePrefix("서울특별시")
        return key.lowercase().ifEmpty { name.trim().lowercase() }.take(ORGANIZATION_KEY_LENGTH)
    }

    fun seriesKey(source: VolunteerSource, registrant: String, title: String): String =
        "${source.name}|${organizationKey(registrant)}|${titleKey(title)}".take(KEY_LENGTH)

    /** 두 기관 이름이 같은 곳을 가리킬 만큼 닮았다 (한쪽 키가 다른 쪽을 품는다: "서울대병원" ⊂ "서울대병원자원봉사센터") */
    fun sameOrganization(a: String, b: String): Boolean {
        val keyA = organizationKey(a)
        val keyB = organizationKey(b)
        if (keyA.length < 2 || keyB.length < 2) return false
        return keyA == keyB || keyA.contains(keyB) || keyB.contains(keyA)
    }

    /** 두 기관 이름 묶음이 서로 다른 지점이다 ("돌봄센터 13호점" ≠ "돌봄센터(15호점)"). 한쪽이라도 지점 번호가 없으면 false */
    fun differentBranch(a: Collection<String>, b: Collection<String>): Boolean {
        val branchesA = a.flatMap { name -> BRANCH.findAll(name).map { it.groupValues[1] } }.toSet()
        val branchesB = b.flatMap { name -> BRANCH.findAll(name).map { it.groupValues[1] } }.toSet()
        return branchesA.isNotEmpty() && branchesB.isNotEmpty() && branchesA.intersect(branchesB).isEmpty()
    }

    /** 주소·장소 글에서 처음 나오는 도로명 주소 (도로명 + 건물번호, 띄어쓰기 없이). 없으면 null */
    fun addressKey(text: String?): String? =
        text?.let(ROAD_ADDRESS::find)?.let { "${it.groupValues[1]}${it.groupValues[2]}".filterNot(Char::isWhitespace) }

    /**
     * AI 요약 재사용 키. 회차마다 바뀌는 날짜·시각·요일을 지운 본문으로 만든다.
     * 본문이 없으면 null (요약할 내용이 없다).
     */
    fun contentKey(organizationName: String, title: String, parts: List<String?>): String? {
        val body = parts.filterNotNull().filter(String::isNotBlank)
        if (body.isEmpty()) return null
        val normalized = body.joinToString("\n") { part ->
            SESSION_PATTERNS.fold(part) { text, pattern -> pattern.replace(text, " ") }
                .replace(Regex("""\s+"""), " ").trim()
        }
        return sha256("$CONTENT_KEY_VERSION|${organizationKey(organizationName)}|${titleKey(title)}|$normalized")
    }

    /** HTML 조각을 읽기 좋은 평문으로 (줄바꿈은 남긴다) */
    fun plain(text: String?): String? = text
        ?.replace(Regex("""(?i)<br\s*/?>|</p>|</div>|</li>"""), "\n")
        ?.replace(Regex("""<[^>]+>"""), "")
        ?.replace("&nbsp;", " ")?.replace("&lt;", "<")?.replace("&gt;", ">")
        ?.replace("&quot;", "\"")?.replace("&#39;", "'")?.replace("&amp;", "&")
        ?.lines()?.joinToString("\n") { it.trim() }
        ?.replace(Regex("""\n{3,}"""), "\n\n")
        ?.trim()
        ?.ifEmpty { null }

    /** 본문 속 이메일을 가린다 (담당자 개인 메일일 수 있다). 신청은 원문 링크로 안내한다 */
    fun maskEmails(text: String): String = EMAIL.replace(text, "[이메일]")

    /** 출처가 두 번 감싼 HTML 엔티티(&amp;#39;)를 푼다 */
    fun unescape(text: String): String = text
        .replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&nbsp;", " ").replace(NUMERIC_ENTITY) { it.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: it.value }
        .trim()

    fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    const val KEY_LENGTH = 300
    const val ORGANIZATION_KEY_LENGTH = 100
    private const val CONTENT_KEY_VERSION = "v1"
}
