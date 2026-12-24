package duit.server.domain.job.entity

/** 공고 글에서 읽어 낸 특징. 필터가 SQL 로 거를 수 있게 공고에 저장한다. 읽는 규칙은 `reading.JobTraitReader` */
data class JobTraits(
    val facilityType: FacilityType,
    /** [JobCareer.bitsOf] */
    val careerBits: Int,
    /** [JobShiftTime.bitsOf]. 근무를 알 수 없으면 0 */
    val shiftBits: Int,
)
