package duit.server.domain.job.entity

/** 공고를 낸 기관의 종류. 판단 규칙은 `reading.FacilityTypeReader` */
enum class FacilityType(val displayName: String) {
    HOSPITAL("병원·의원"),
    CARE_HOSPITAL("요양병원"),
    CARE_FACILITY("요양원·복지시설"),
    OTHER("그 외"),
}
