package duit.server.domain.job.service

/**
 * 고용24 근무지 원문을 주소 검색용 기본 주소로 정리한다.
 *
 * 원문은 `(우편번호) 도로명주소, 상세주소 (참고항목)` 형식이다. 상세주소·참고항목·군더더기를 떼고
 * "도로명 + 건물번호" 까지만 남긴다. 운영 활성 공고 주소 517개 기준 99.4% 가 좌표로 바뀌었다 (나머지는 주소 DB 에 없음).
 */
object WorkAddressNormalizer {
    private val ZIP_PREFIX = Regex("""(?U)^\s*\(\d{5}\)\s*""")
    private val ROAD_ADDRESS = Regex("""(?U)^(.*?(?:로|길)\s+(?:지하\s*)?\d+(?:-\d+)?)(?![\d-])""")
    private val UNCLOSED_PARENTHESIS = Regex("""(?U)\s*\([^)]*$""")
    private val TRAILING_PARENTHESES = Regex("""(?U)(\s*\([^()]*\))+\s*$""")
    private val TRAILING_PUNCTUATION = Regex("""(?U)[\s\-·・]+$""")
    // 주소 검색 API 가 거부하는 특수문자
    private val FORBIDDEN = Regex("""[%=><\[\]]""")
    private val SPACES = Regex("""(?U)\s+""")
    private val BUILDING_NUMBER = Regex("""(\d+)(?:-(\d+))?$""")

    const val MAX_LENGTH = 255

    fun normalize(workRegion: String?): String? {
        val withoutZip = ZIP_PREFIX.replace(workRegion ?: return null, "")
        val base = SPACES.replace(withoutZip.substringBefore(','), " ").trim()
        val road = ROAD_ADDRESS.find(base)?.groupValues?.get(1)
            ?: base.replace(UNCLOSED_PARENTHESIS, "")
                .replace(TRAILING_PUNCTUATION, "")
                .replace(TRAILING_PARENTHESES, "")
                .replace(TRAILING_PUNCTUATION, "")
        return SPACES.replace(FORBIDDEN.replace(road, " "), " ").trim().take(MAX_LENGTH).ifEmpty { null }
    }

    /** 주소 끝의 건물번호 (본번-부번). 검색 결과가 같은 건물인지 확인하는 데 쓴다 */
    fun buildingNumber(address: String): BuildingNumber? =
        BUILDING_NUMBER.find(address)?.let { match ->
            BuildingNumber(match.groupValues[1].toInt(), match.groupValues[2].ifEmpty { "0" }.toInt())
        }

    data class BuildingNumber(val main: Int, val sub: Int)
}
