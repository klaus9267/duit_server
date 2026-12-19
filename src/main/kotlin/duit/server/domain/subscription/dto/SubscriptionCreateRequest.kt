package duit.server.domain.subscription.dto

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.volunteer.entity.VolunteerEligibility
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

@Schema(
    description = """
        구독 생성 요청 — type 별 필수 필드:
        EVENT_KEYWORD/JOB_KEYWORD → keyword,  EVENT_HOST → hostId,  EVENT_TYPE → eventTypeCode,  JOB_COMPANY → companyId
        VOLUNTEER_KEYWORD → keyword,  VOLUNTEER_ORGANIZATION → volunteerOrganizationId,  VOLUNTEER_REGION → region (+ sigungu)
        봉사 구독은 eligibility 로 지원 자격을 고른다 (없으면 ALL)
    """
)
data class SubscriptionCreateRequest(
    @field:NotNull(message = "type 은 필수입니다")
    @field:Schema(description = "구독 종류", example = "EVENT_HOST")
    val type: SubscriptionType,

    @field:Schema(description = "키워드 (KEYWORD 타입 전용)", example = "AI 컨퍼런스")
    val keyword: String? = null,

    @field:Schema(description = "주최 ID (EVENT_HOST 전용)", example = "1")
    val hostId: Long? = null,

    @field:Schema(description = "행사 유형 코드 (EVENT_TYPE 전용, GET /api/v1/event-types 의 code)", example = "CONFERENCE")
    val eventTypeCode: String? = null,

    @field:Schema(description = "[Deprecated: eventTypeCode 사용] 옛 앱의 행사 유형 (EVENT_TYPE 전용). eventTypeCode 가 없을 때만 읽는다", example = "CONFERENCE", deprecated = true)
    val eventType: String? = null,

    @field:Schema(description = "회사 ID (JOB_COMPANY 전용)", example = "42")
    val companyId: Long? = null,

    @field:Schema(description = "봉사 기관 ID (VOLUNTEER_ORGANIZATION 전용, GET /api/v1/volunteers/organizations 의 id)", example = "7")
    val volunteerOrganizationId: Long? = null,

    @field:Schema(description = "봉사 지역 (VOLUNTEER_REGION 전용)", example = "SEOUL")
    val region: WorkRegion? = null,

    @field:Schema(description = "봉사 시군구 (VOLUNTEER_REGION 전용, 선택. 피드 응답의 sigungu 값)", example = "종로구")
    @field:Size(max = 40, message = "시군구는 40자 이하로 입력해 주세요")
    val sigungu: String? = null,

    @field:Schema(
        description = """봉사 지원 자격 (봉사 구독 전용, 기본 ALL)
- ALL: 상관없음
- NURSING_STUDENT: 간호학생 — 면허가 있어야 하는 봉사는 알리지 않는다
- NURSE: 간호사 — 학생만 받는 봉사는 알리지 않는다""",
        example = "NURSING_STUDENT",
    )
    val eligibility: VolunteerEligibility? = null,
)
