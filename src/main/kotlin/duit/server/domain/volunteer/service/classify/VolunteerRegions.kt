package duit.server.domain.volunteer.service.classify

import duit.server.domain.job.entity.WorkRegion

/**
 * 출처의 지역 표기 → [WorkRegion] 과 시군구.
 *
 * 2026년 광주·전남 통합 뒤 VMS 는 "전남광주"(지역코드 0118, 주소 "전남광주통합특별시 ...")로 묶어 적는다.
 * 옛 광주광역시는 자치구(○○구)만, 옛 전라남도는 시·군만 있어 시군구로 광주/전남을 가른다.
 */
object VolunteerRegions {
    /** 1365 시도 코드 (행정표준기관코드). 특별자치도 전환 뒤의 새 코드도 함께 둔다 */
    private val SIDO_CODES = mapOf(
        "6110000" to WorkRegion.SEOUL,
        "6260000" to WorkRegion.BUSAN,
        "6270000" to WorkRegion.DAEGU,
        "6280000" to WorkRegion.INCHEON,
        "6290000" to WorkRegion.GWANGJU,
        "6300000" to WorkRegion.DAEJEON,
        "6310000" to WorkRegion.ULSAN,
        "5690000" to WorkRegion.SEJONG,
        "6410000" to WorkRegion.GYEONGGI,
        "6420000" to WorkRegion.GANGWON,
        "6530000" to WorkRegion.GANGWON,
        "6430000" to WorkRegion.CHUNGBUK,
        "6440000" to WorkRegion.CHUNGNAM,
        "6450000" to WorkRegion.JEONBUK,
        "6540000" to WorkRegion.JEONBUK,
        "6460000" to WorkRegion.JEONNAM,
        "6470000" to WorkRegion.GYEONGBUK,
        "6480000" to WorkRegion.GYEONGNAM,
        "6500000" to WorkRegion.JEJU,
    )

    /** 주소·지역 이름의 첫머리. 긴 이름을 먼저 본다 ("전남광주" 가 "전남" 보다 먼저) */
    private val PREFIXES: List<Pair<String, WorkRegion?>> = listOf(
        "전남광주" to null, "광주전남" to null,
        "서울" to WorkRegion.SEOUL, "부산" to WorkRegion.BUSAN, "대구" to WorkRegion.DAEGU,
        "인천" to WorkRegion.INCHEON, "광주" to WorkRegion.GWANGJU, "대전" to WorkRegion.DAEJEON,
        "울산" to WorkRegion.ULSAN, "세종" to WorkRegion.SEJONG, "경기" to WorkRegion.GYEONGGI,
        "강원" to WorkRegion.GANGWON, "충북" to WorkRegion.CHUNGBUK, "충청북" to WorkRegion.CHUNGBUK,
        "충남" to WorkRegion.CHUNGNAM, "충청남" to WorkRegion.CHUNGNAM, "전북" to WorkRegion.JEONBUK,
        "전라북" to WorkRegion.JEONBUK, "전남" to WorkRegion.JEONNAM, "전라남" to WorkRegion.JEONNAM,
        "경북" to WorkRegion.GYEONGBUK, "경상북" to WorkRegion.GYEONGBUK, "경남" to WorkRegion.GYEONGNAM,
        "경상남" to WorkRegion.GYEONGNAM, "제주" to WorkRegion.JEJU,
    )
    private val SIDO_TOKEN = Regex("""^(.+(특별시|광역시|특별자치시|특별자치도|통합특별시|도)|서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충북|충남|전북|전남|경북|경남|제주|전남광주)$""")
    private val SIGUNGU_TOKEN = Regex("""^[가-힣]{1,10}(시|군|구)$""")
    private val POSTAL_CODE = Regex("""^\(?\d{5}\)?\s*""")
    private val BRACKETED_AREA = Regex("""^\[([^]]+)]\s*""")

    fun ofSidoCode(code: String?): WorkRegion? = code?.trim()?.let(SIDO_CODES::get)

    /**
     * 주소나 지역 이름 → 지역. "[서울] 서울특별시 영등포구" 처럼 앞에 대괄호 지역이 있어도 된다.
     * 전남광주는 시군구로 가른다. 시군구를 모르면 null.
     */
    fun ofText(text: String?): WorkRegion? {
        val cleaned = normalize(text) ?: return null
        val (_, region) = PREFIXES.firstOrNull { (prefix, _) -> cleaned.startsWith(prefix) } ?: return null
        return region ?: sigunguOf(cleaned)?.let(::splitMergedGwangjuJeonnam)
    }

    /** 주소의 시군구 (첫 번째 시·군·구 낱말). 세종처럼 시군구가 없으면 null */
    fun sigunguOf(text: String?): String? {
        val cleaned = normalize(text) ?: return null
        return cleaned.split(Regex("""\s+"""))
            .dropWhile { SIDO_TOKEN.matches(it) }
            .firstOrNull()
            ?.takeIf { SIGUNGU_TOKEN.matches(it) && !SIDO_TOKEN.matches(it) }
    }

    private fun splitMergedGwangjuJeonnam(sigungu: String): WorkRegion =
        if (sigungu.endsWith("구")) WorkRegion.GWANGJU else WorkRegion.JEONNAM

    private fun normalize(text: String?): String? = text
        ?.trim()
        ?.replace(BRACKETED_AREA, "")
        ?.replace(POSTAL_CODE, "")
        ?.trim()
        ?.takeIf(String::isNotEmpty)
}
