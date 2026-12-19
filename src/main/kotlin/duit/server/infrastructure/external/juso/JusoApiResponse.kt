package duit.server.infrastructure.external.juso

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** 주소기반산업지원서비스 검색·좌표 API 공통 응답 껍데기 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class JusoApiResponse<T>(val results: Results<T> = Results()) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Results<T>(val common: Common = Common(), val juso: List<T>? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Common(val errorCode: String = "", val errorMessage: String? = null)
}

/** 도로명주소 검색 API 결과 중 좌표 API 에 넘길 값 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class JusoAddress(
    val admCd: String = "",
    val rnMgtSn: String = "",
    val udrtYn: String = "",
    val buldMnnm: String = "",
    val buldSlno: String = "",
)

/** 좌표 API 결과 (UTM-K). 국외 반출·표시 금지 자료라 toString 에서도 값을 감춘다 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class JusoCoordinate(val entX: String? = null, val entY: String? = null) {
    override fun toString(): String = "JusoCoordinate(***)"
}
