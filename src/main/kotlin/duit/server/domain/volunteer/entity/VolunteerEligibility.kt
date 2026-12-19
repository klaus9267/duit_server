package duit.server.domain.volunteer.entity

/**
 * 자격 필터. "이 사람이 지원할 수 있는가" 로 거른다 (대상으로 콕 집었는지가 아니다).
 * 청소년 전용 봉사는 필터와 관계없이 피드에 나오지 않는다 ([VolunteerTraits.youthOnly]).
 */
enum class VolunteerEligibility(val displayName: String) {
    ALL("모두"),
    NURSING_STUDENT("간호학생"),
    NURSE("간호사");
}
