package duit.server.infrastructure.external.juso

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import duit.server.domain.job.service.WorkAddressNormalizer
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import kotlin.math.roundToInt

/**
 * 주소 문자열 → UTM-K 좌표. 도로명주소 검색 API 로 주소 코드를 얻고 좌표제공 API 로 좌표를 받는다.
 *
 * 두 API 키는 운영 서버 주소로만 등록돼 있어 운영에서만 동작한다. 키가 없으면 [enabled] 가 false 다.
 * 좌표는 국외 반출·인터넷 표시가 금지된 자료라 로그에 남기지 않는다.
 */
@Component
class JusoGeocoder(
    @Value("\${api.juso.search-key:}") private val searchKey: String,
    @Value("\${api.juso.coord-key:}") private val coordKey: String,
    @Qualifier(JusoClientConfig.REST_CLIENT) private val restClient: RestClient,
) {
    val enabled: Boolean get() = searchKey.isNotBlank() && coordKey.isNotBlank()

    private val objectMapper = ObjectMapper().registerKotlinModule()
        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

    // 예외 메시지에는 요청 URL(키 포함)이 들어갈 수 있어 예외 종류만 남긴다
    fun geocode(address: String): GeocodeResult = try {
        resolve(address)
    } catch (e: Exception) {
        GeocodeResult.Failed(listOfNotNull(e, e.cause).joinToString(" <- ") { it.javaClass.simpleName }, configError = false)
    }

    private fun resolve(address: String): GeocodeResult {
        // 건물번호가 없으면 검색 결과가 같은 건물인지 확인할 수 없다
        val buildingNumber = WorkAddressNormalizer.buildingNumber(address) ?: return GeocodeResult.NotFound

        val search = call(
            "/addrlink/addrLinkApi.do",
            mapOf("confmKey" to searchKey, "keyword" to address, "currentPage" to "1", "countPerPage" to "5"),
            object : TypeReference<JusoApiResponse<JusoAddress>>() {},
        )
        errorOf(search.results.common)?.let { return it }

        val match = search.results.juso.orEmpty().firstOrNull {
            it.buldMnnm.toIntOrNull() == buildingNumber.main && it.buldSlno.toIntOrNull() == buildingNumber.sub
        } ?: return GeocodeResult.NotFound

        val coordinate = call(
            "/addrlink/addrCoordApi.do",
            mapOf(
                "confmKey" to coordKey,
                "admCd" to match.admCd,
                "rnMgtSn" to match.rnMgtSn,
                "udrtYn" to match.udrtYn,
                "buldMnnm" to match.buldMnnm,
                "buldSlno" to match.buldSlno,
            ),
            object : TypeReference<JusoApiResponse<JusoCoordinate>>() {},
        )
        errorOf(coordinate.results.common)?.let { return it }

        val point = coordinate.results.juso?.firstOrNull() ?: return GeocodeResult.NotFound
        val x = point.entX?.toDoubleOrNull() ?: return GeocodeResult.NotFound
        val y = point.entY?.toDoubleOrNull() ?: return GeocodeResult.NotFound
        return GeocodeResult.Found(x.roundToInt(), y.roundToInt())
    }

    private fun <T> call(path: String, params: Map<String, String>, type: TypeReference<JusoApiResponse<T>>): JusoApiResponse<T> {
        val body = restClient.get()
            .uri { builder ->
                builder.path(path).queryParam("resultType", "json")
                params.forEach { (name, value) -> builder.queryParam(name, "{$name}") }
                builder.build(params)
            }
            .retrieve()
            .body(String::class.java)
            ?: error("빈 응답")
        return objectMapper.readValue(body, type)
    }

    private fun errorOf(common: JusoApiResponse.Common): GeocodeResult? = when (common.errorCode) {
        "0" -> null
        in CONFIG_ERRORS -> GeocodeResult.Failed("${common.errorCode} ${common.errorMessage}", configError = true)
        in TRANSIENT_ERRORS -> GeocodeResult.Failed("${common.errorCode} ${common.errorMessage}", configError = false)
        // 그 밖의 코드는 검색어 문제(너무 짧음, 특수문자, 상세주소 부족 등)라 다시 불러도 결과가 같다
        else -> GeocodeResult.NotFound
    }

    companion object {
        // E0001 승인되지 않은 키, E0014 개발 승인키 기간 만료
        private val CONFIG_ERRORS = setOf("E0001", "E0014")
        // E0007 짧은 시간에 너무 많은 요청, -999 시스템 오류
        private val TRANSIENT_ERRORS = setOf("E0007", "-999")
    }
}

sealed interface GeocodeResult {
    data class Found(val utmkX: Int, val utmkY: Int) : GeocodeResult {
        override fun toString(): String = "Found(***)"
    }

    data object NotFound : GeocodeResult

    /** [configError] 는 키 문제라 같은 실행에서 더 불러도 소용이 없다 */
    data class Failed(val reason: String, val configError: Boolean) : GeocodeResult
}
