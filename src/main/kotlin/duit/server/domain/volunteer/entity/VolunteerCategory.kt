package duit.server.domain.volunteer.entity

/**
 * 간호사·간호학생에게 맞는 정도로 나눈 봉사 분류. 앞에 있을수록 더 맞다 (같은 카드에 여러 분류가 섞이면 앞의 것을 쓴다).
 *
 * - [NURSING]: 간호 역량을 쓰거나 간호 인력을 찾는 봉사 (활력징후 측정, 진료 보조, 의료봉사, 간호학생 모집)
 * - [MEDICAL_SITE]: 병원·보건소·호스피스 같은 의료 현장의 봉사
 * - [HEALTH_CAMPAIGN]: 헌혈, 금연, 치매 인식 같은 건강 캠페인
 * - [CARE]: 요양·장애인 시설의 돌봄 봉사
 * - [OTHER]: 그 밖의 봉사 (피드 기본값에서 뺀다)
 */
enum class VolunteerCategory(val displayName: String) {
    NURSING("간호 역량"),
    MEDICAL_SITE("병원·보건 현장"),
    HEALTH_CAMPAIGN("건강 캠페인"),
    CARE("돌봄"),
    OTHER("기타");

    companion object {
        /** 피드에서 분류를 고르지 않았을 때 */
        val DEFAULT_FEED: Set<VolunteerCategory> = setOf(NURSING, MEDICAL_SITE, HEALTH_CAMPAIGN)

        /** 상세(본문)를 읽어 둘 분류. 기타는 목록 값만 둔다 */
        val DETAIL_WORTHY: Set<VolunteerCategory> = setOf(NURSING, MEDICAL_SITE, HEALTH_CAMPAIGN, CARE)

        /** 지역 구독 알림을 보낼 분류. 돌봄·캠페인까지 알리면 하루 수십 건이라 뺀다 */
        val REGION_ALERT: Set<VolunteerCategory> = setOf(NURSING, MEDICAL_SITE)
    }
}
