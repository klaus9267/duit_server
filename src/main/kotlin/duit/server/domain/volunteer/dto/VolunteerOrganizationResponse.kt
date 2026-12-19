package duit.server.domain.volunteer.dto

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.entity.VolunteerOrganization
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "봉사 기관")
data class VolunteerOrganizationResponse(
    @field:Schema(description = "기관 ID", example = "7")
    val id: Long,

    @field:Schema(description = "기관 이름", example = "서울대학교병원")
    val name: String,

    @field:Schema(description = "지역", nullable = true)
    val region: WorkRegion?,

    @field:Schema(description = "시군구", nullable = true)
    val sigungu: String?,

    @field:Schema(description = "모집 중·예정 카드 수", example = "2")
    val openProgramCount: Int,

    @field:Schema(description = "전체 카드 수 (지난 모집 포함)", example = "11")
    val programCount: Int,
) {
    companion object {
        fun from(organization: VolunteerOrganization) = VolunteerOrganizationResponse(
            id = organization.id!!,
            name = organization.name,
            region = organization.region,
            sigungu = organization.sigungu,
            openProgramCount = organization.openProgramCount,
            programCount = organization.programCount,
        )
    }
}

@Schema(description = "봉사 기관 상세")
data class VolunteerOrganizationDetailResponse(
    @field:Schema(description = "기관")
    val organization: VolunteerOrganizationResponse,

    @field:Schema(description = "이 기관을 구독한 내 구독 ID (VOLUNTEER_ORGANIZATION. 없거나 로그인하지 않으면 null)", nullable = true)
    val subscriptionId: Long?,

    @field:Schema(description = "기관의 카드 (모집 중·예정 먼저, 그다음 최근 활동 순. 지난 모집은 모집 이력이다)")
    val programs: List<VolunteerSummaryResponse>,
)
