package duit.server.infrastructure.external.job.alio

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** 공공데이터포털 재정경제부_공공기관 채용정보 조회서비스(15125273) `/list` 응답 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class AlioListResponse(
    val resultCode: Int? = null,
    val resultMsg: String? = null,
    val totalCount: Long? = null,
    val result: List<Recruitment>? = null,
) {
    /** 목록 항목. 쉼표로 구분된 `*Lst` 코드와 `*NmLst` 이름은 같은 순서다 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Recruitment(
        /** 채용공시일련번호 */
        val recrutPblntSn: Long? = null,
        /** 기관명 */
        val instNm: String? = null,
        /** 채용공고제목 */
        val recrutPbancTtl: String? = null,
        /** 고용유형 코드 목록 (R1010 정규직, R1030 무기계약직, R1040 비정규직, R1060·R1070 청년인턴) */
        val hireTypeLst: String? = null,
        val hireTypeNmLst: String? = null,
        /** 근무지역 코드 목록 (R3010 서울 ~ R3027 전남광주, R3030 해외) */
        val workRgnLst: String? = null,
        val workRgnNmLst: String? = null,
        /** 채용구분명 (신입, 경력, 신입+경력) */
        val recrutSeNm: String? = null,
        /** 채용인원 */
        val recrutNope: Long? = null,
        /** 공고시작일자 (yyyyMMdd) */
        val pbancBgngYmd: String? = null,
        /** 공고종료일자 (yyyyMMdd) */
        val pbancEndYmd: String? = null,
        /** 신청자격내용 */
        val aplyQlfcCn: String? = null,
        /** 전형절차방법설명 */
        val scrnprcdrMthdExpln: String? = null,
        /** 우대조건내용 */
        val prefCondCn: String? = null,
        /** 우대내용 */
        val prefCn: String? = null,
        /** 학력조건명 목록 */
        val acbgCondNmLst: String? = null,
    )
}
