package duit.server.domain.job.service

/** 주소의 광역자치단체. 2026년에 통합한 광주·전남은 한 지역으로 본다 */
internal object Province {
    private val postalCode = Regex("""^\(?\d{5}\)?""")
    private val prefixes = listOf(
        "서울" to "서울", "부산" to "부산", "대구" to "대구", "인천" to "인천",
        "광주" to "광주전남", "전남" to "광주전남", "전라남" to "광주전남",
        "대전" to "대전", "울산" to "울산", "세종" to "세종", "경기" to "경기", "강원" to "강원",
        "충북" to "충북", "충청북" to "충북", "충남" to "충남", "충청남" to "충남",
        "전북" to "전북", "전라북" to "전북", "경북" to "경북", "경상북" to "경북",
        "경남" to "경남", "경상남" to "경남", "제주" to "제주",
    )

    /** 주소 첫 낱말로 정한다. 쉼표로 나열한 지역 목록(잡알리오 `서울, 인천`)은 한 곳으로 정할 수 없어 null */
    fun of(address: String?): String? {
        val first = address?.trim()?.replace(postalCode, "")?.trim()?.substringBefore(' ')
            ?.takeUnless { it.contains(',') }
            ?: return null
        return prefixes.firstOrNull { (prefix, _) -> first.startsWith(prefix) }?.second
    }
}
