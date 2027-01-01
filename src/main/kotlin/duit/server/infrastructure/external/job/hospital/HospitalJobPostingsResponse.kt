package duit.server.infrastructure.external.job.hospital

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** 듀잇 서퍼 `GET /api/v1/hospital-job-postings` 응답 (schemaVersion `hospital-job-postings-api.v1`). 날짜는 한국 시간 `yyyy-MM-dd` */
@JsonIgnoreProperties(ignoreUnknown = true)
data class HospitalJobPostingsResponse(
    val schemaVersion: String? = null,
    /** 공개 중인 공고를 빠짐없이 담았고 수집이 최근까지 돌았을 때만 true. false 면 빠진 공고를 내리지 않는다 */
    val complete: Boolean = false,
    val lastCollectedAt: String? = null,
    val postings: List<Posting>? = null,
    /** 병원이나 저작권자의 요청으로 게시를 중단한 공고. 듀잇은 이 공고를 지운다. postings 에는 오지 않는다 */
    val withdrawn: List<Withdrawn>? = null,
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Withdrawn(
        val id: String? = null,
        val withdrawnAt: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Posting(
        /** `HOSP-` + 24자리 16진수. 서퍼 공고 ID 에서 만들어 바뀌지 않는다 */
        val id: String? = null,
        val title: String? = null,
        /** 병원 채용 페이지의 공고 본문 주소 (본문 주소가 없으면 목록 주소) */
        val url: String? = null,
        /** 공고가 올라온 채용 목록 주소. 본문 주소를 쓸 수 없을 때 대신 쓴다 */
        val listUrl: String? = null,
        val hospital: Hospital? = null,
        /** 병원과 다른 곳에서 일하는 공고일 때 그곳. 병원에서 일하면 null */
        val workplace: Workplace? = null,
        /** 목록에 적힌 게시일 */
        val postedOn: String? = null,
        val applicationStart: String? = null,
        val applicationEnd: String? = null,
        /** fixed, until_filled(채용시까지), always_open(상시), unknown */
        val deadlineKind: String? = null,
        /**
         * 더 새 소식이 없으면 이날까지 보여 준다. 마감일이 있으면 마감일.
         * 최근(30일 안)에 내려간 공고도 함께 오며, 그때는 내려간 전날이라 바로 비활성이 된다
         */
        val visibleUntil: String? = null,
        val nurseRoles: List<String>? = null,
        val employmentTypes: List<String>? = null,
        val careerLevels: List<String>? = null,
        val details: Details? = null,
        /** 서퍼가 같은 공고라고 판정한 듀잇 공고(고용24·잡알리오) ID */
        val sameAsDuitPostingIds: List<Long>? = null,
        val firstSeenAt: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Hospital(
        val name: String? = null,
        /** 행정구역 시도 코드 2자리 (11 서울 ~ 50 제주) */
        val regionCode: String? = null,
        /** 예: 서울 송파구 */
        val region: String? = null,
        val address: String? = null,
        val homepage: String? = null,
    )

    /** 주소와 시도 가운데 하나는 있다 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Workplace(
        /** 예: 세브란스헬스체크업(서울역) */
        val name: String? = null,
        val address: String? = null,
        /** 예: 경기 */
        val region: String? = null,
        val regionCode: String? = null,
    )

    /** 공고 본문에서 뽑은 요약 (항목마다 300자 이내, 없으면 null) */
    @JsonIgnoreProperties(ignoreUnknown = true)
    data class Details(
        val headcount: String? = null,
        val workplace: String? = null,
        val duties: String? = null,
        val requirements: String? = null,
        val preferences: String? = null,
        val workSchedule: String? = null,
        val salary: String? = null,
        val selectionSteps: String? = null,
        val applyMethod: String? = null,
        val documents: String? = null,
    )
}
