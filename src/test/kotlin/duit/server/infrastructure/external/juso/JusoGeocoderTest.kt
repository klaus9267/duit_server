package duit.server.infrastructure.external.juso

import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount.never
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.RequestMatcher
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import org.springframework.web.util.UriComponentsBuilder
import java.io.IOException
import java.net.URLDecoder

@DisplayName("JusoGeocoder 주소 → 좌표")
class JusoGeocoderTest {

    private lateinit var server: MockRestServiceServer
    private lateinit var geocoder: JusoGeocoder

    private val address = "서울특별시 중구 세종대로 110"

    @BeforeEach
    fun setUp() {
        val builder = RestClient.builder().baseUrl("https://business.juso.go.kr")
        server = MockRestServiceServer.bindTo(builder).build()
        geocoder = JusoGeocoder(SEARCH_KEY, COORD_KEY, builder.build())
    }

    @Test
    @DisplayName("검색 결과 중 건물번호가 같은 주소의 좌표를 미터 단위 정수로 돌려준다")
    fun resolvesCoordinates() {
        server.expect(requestTo(containsString("/addrlink/addrLinkApi.do")))
            .andExpect(query("confmKey", SEARCH_KEY)).andExpect(query("keyword", address)).andExpect(query("resultType", "json"))
            .andRespond(json(search(errorCode = "0", juso(main = "110", sub = "1"), juso(main = "110", sub = "0"))))
        server.expect(requestTo(containsString("/addrlink/addrCoordApi.do")))
            .andExpect(query("confmKey", COORD_KEY)).andExpect(query("buldMnnm", "110")).andExpect(query("buldSlno", "0"))
            .andExpect(query("admCd", "1114010300")).andExpect(query("rnMgtSn", "111403101004")).andExpect(query("udrtYn", "0"))
            .andRespond(json(coordinate(errorCode = "0", entX = "953000.4", entY = "1952000.6")))

        assertEquals(GeocodeResult.Found(953000, 1952001), geocoder.geocode(address))
        server.verify()
    }

    @Test
    @DisplayName("건물번호가 같은 결과가 없거나 결과가 없으면 NotFound, 좌표 API 는 부르지 않는다")
    fun notFoundWithoutMatchingBuilding() {
        server.expect(requestTo(containsString("addrLinkApi.do"))).andRespond(json(search("0", juso(main = "111", sub = "0"))))
        server.expect(never(), requestTo(containsString("addrCoordApi.do")))
        assertEquals(GeocodeResult.NotFound, geocoder.geocode(address))

        server.reset()
        server.expect(requestTo(containsString("addrLinkApi.do"))).andRespond(json(search("0")))
        assertEquals(GeocodeResult.NotFound, geocoder.geocode(address))
        server.verify()
    }

    @Test
    @DisplayName("오류 코드: 호출 제한·시스템 오류는 일시 실패, 키 오류는 설정 오류, 검색어 문제는 NotFound")
    fun mapsErrorCodes() {
        assertEquals(GeocodeResult.Failed("E0007 잠시 후 이용", configError = false), searchFailsWith("E0007", "잠시 후 이용"))
        assertEquals(GeocodeResult.Failed("-999 시스템 오류", configError = false), searchFailsWith("-999", "시스템 오류"))
        assertEquals(GeocodeResult.Failed("E0001 승인되지 않은 KEY", configError = true), searchFailsWith("E0001", "승인되지 않은 KEY"))
        assertEquals(GeocodeResult.NotFound, searchFailsWith("E0006", "주소를 상세히 입력"))
    }

    @Test
    @DisplayName("좌표 API 가 호출 제한이면 일시 실패, 좌표가 비어 있으면 NotFound")
    fun coordinateApiFailures() {
        server.expect(requestTo(containsString("addrLinkApi.do"))).andRespond(json(search("0", juso(main = "110", sub = "0"))))
        server.expect(requestTo(containsString("addrCoordApi.do"))).andRespond(json(coordinate("E0007", null, null)))
        assertEquals(GeocodeResult.Failed("E0007 null", configError = false), geocoder.geocode(address))

        server.reset()
        server.expect(requestTo(containsString("addrLinkApi.do"))).andRespond(json(search("0", juso(main = "110", sub = "0"))))
        server.expect(requestTo(containsString("addrCoordApi.do"))).andRespond(json(coordinate("0", entX = null, entY = "1")))
        assertEquals(GeocodeResult.NotFound, geocoder.geocode(address))
    }

    @Test
    @DisplayName("네트워크 오류는 일시 실패이고, 사유에 요청 URL(키)이 들어가지 않는다")
    fun networkErrorDoesNotLeakKey() {
        server.expect(requestTo(containsString("addrLinkApi.do"))).andRespond { throw IOException("GET https://business.juso.go.kr/?confmKey=$SEARCH_KEY") }

        val result = geocoder.geocode(address)

        assertTrue(result is GeocodeResult.Failed && !result.configError)
        assertFalse(result.toString().contains(SEARCH_KEY))
    }

    @Test
    @DisplayName("건물번호가 없는 주소는 확인할 수 없으니 호출하지 않고 NotFound")
    fun noBuildingNumber() {
        server.expect(never(), requestTo(containsString("addrlink")))
        assertEquals(GeocodeResult.NotFound, geocoder.geocode("서울특별시 중구 세종대로"))
        server.verify()
    }

    @Test
    @DisplayName("키가 하나라도 없으면 비활성, 좌표는 toString 에 드러나지 않는다")
    fun disabledWithoutKeysAndHidesCoordinates() {
        assertFalse(JusoGeocoder("", COORD_KEY, RestClient.create()).enabled)
        assertFalse(JusoGeocoder(SEARCH_KEY, " ", RestClient.create()).enabled)
        assertTrue(geocoder.enabled)
        assertEquals("Found(***)", GeocodeResult.Found(1, 2).toString())
        assertEquals("JusoCoordinate(***)", JusoCoordinate("1", "2").toString())
    }

    private fun searchFailsWith(code: String, message: String): GeocodeResult {
        server.reset()
        server.expect(requestTo(containsString("addrLinkApi.do")))
            .andRespond(json("""{"results":{"common":{"errorCode":"$code","errorMessage":"$message"},"juso":null}}"""))
        return geocoder.geocode(address)
    }

    private fun query(name: String, expected: String) = RequestMatcher { request ->
        val raw = UriComponentsBuilder.fromUri(request.uri).build().queryParams.getFirst(name)
        assertEquals(expected, raw?.let { URLDecoder.decode(it, Charsets.UTF_8) }, "query parameter $name")
    }

    private fun json(body: String) = withSuccess(body, MediaType.APPLICATION_JSON)

    private fun juso(main: String, sub: String) =
        """{"roadAddrPart1":"서울특별시 중구 세종대로 $main","admCd":"1114010300","rnMgtSn":"111403101004","udrtYn":"0","buldMnnm":"$main","buldSlno":"$sub","zipNo":"04524"}"""

    private fun search(errorCode: String, vararg jusos: String) =
        """{"results":{"common":{"errorCode":"$errorCode","errorMessage":"정상","totalCount":"${jusos.size}"},"juso":[${jusos.joinToString(",")}]}}"""

    private fun coordinate(errorCode: String, entX: String?, entY: String?): String {
        val fields = listOfNotNull(entX?.let { "\"entX\":\"$it\"" }, entY?.let { "\"entY\":\"$it\"" }, "\"bdNm\":\"\"").joinToString(",")
        return """{"results":{"common":{"errorCode":"$errorCode"},"juso":[{$fields}]}}"""
    }

    companion object {
        private const val SEARCH_KEY = "search-key-for-test"
        private const val COORD_KEY = "coord-key-for-test"
    }
}
