package duit.server.domain.volunteer.dto

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.entity.VolunteerLocationPrecision
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.entity.Weekdays
import io.swagger.v3.oas.annotations.media.Schema
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

@Schema(description = "봉사 카드 (같은 봉사의 회차와 출처별 중복 공고를 묶은 것)")
data class VolunteerSummaryResponse(
    @field:Schema(description = "카드 ID (상세·북마크에 쓴다)", example = "1024")
    val id: Long,

    @field:Schema(description = "제목 (DU-IT 행사가 있으면 행사 제목)", example = "2027 겨울방학 대학생 병동 자원봉사자 모집")
    val title: String,

    @field:Schema(description = "기관")
    val organization: VolunteerOrganizationSummary,

    @field:Schema(
        description = """분류
- NURSING: 간호 역량 (활력징후 측정, 진료 보조, 간호학생 모집)
- MEDICAL_SITE: 병원·보건 현장 (병원 안내, 보건소)
- HEALTH_CAMPAIGN: 건강 캠페인 (헌혈, 금연, 치매 예방)
- CARE: 돌봄 (요양원, 장애인 시설)
- OTHER: 기타""",
        example = "MEDICAL_SITE",
    )
    val category: VolunteerCategory,

    @field:Schema(description = "모집 상태 (UPCOMING 모집 예정, OPEN 모집 중, CLOSED 마감)", example = "OPEN")
    val status: VolunteerStatus,

    @field:Schema(description = "지역", example = "SEOUL", nullable = true)
    val region: WorkRegion?,

    @field:Schema(description = "시군구", example = "종로구", nullable = true)
    val sigungu: String?,

    @field:Schema(description = "봉사 장소", example = "서울대학교병원 본관", nullable = true)
    val place: String?,

    @field:Schema(description = "모집 시작일", nullable = true)
    val recruitStartDate: LocalDate?,

    @field:Schema(description = "모집 마감일 (모르면 null). 모집 중인 회차가 여럿이면 가장 가까운 마감일", nullable = true)
    val recruitEndDate: LocalDate?,

    @field:Schema(description = "활동 시작일 (회차가 여럿이면 가장 이른 날)", nullable = true)
    val activityStartDate: LocalDate?,

    @field:Schema(description = "활동 종료일 (회차가 여럿이면 가장 늦은 날)", nullable = true)
    val activityEndDate: LocalDate?,

    @field:Schema(description = "활동 요일 (모르면 null)", nullable = true)
    val weekdays: List<DayOfWeek>?,

    @field:Schema(description = "활동 시간대 (MORNING 6~12시, AFTERNOON 12~18시, EVENING 18시~). 모르면 null", nullable = true)
    val timeSlots: List<TimeSlot>?,

    @field:Schema(description = "모집 인원 (대표 회차)", nullable = true)
    val recruitCount: Int?,

    @field:Schema(description = "신청 인원 (대표 회차, VMS·1365 가 알려 준 값)", nullable = true)
    val appliedCount: Int?,

    @field:Schema(description = "모집 중·예정 회차 수", example = "3")
    val openSessionCount: Int,

    @field:Schema(description = "지원 자격·활동 칩")
    val tags: List<VolunteerTag>,

    @field:Schema(description = "이 카드에 지원할 수 있는 자격 (ALL 은 항상 포함)")
    val eligibleFor: List<VolunteerEligibility>,

    @field:Schema(description = "실린 곳 (DUIT, V1365, VMS)")
    val sources: List<VolunteerSource>,

    @field:Schema(description = "AI 한 줄 요약 (아직 없으면 null)", nullable = true)
    val summary: String?,

    @field:Schema(description = "DU-IT 행사 포스터", nullable = true)
    val thumbnail: String?,

    @field:Schema(description = "DU-IT 행사 ID (DU-IT 에 올라온 봉사면)", nullable = true)
    val eventId: Long?,

    @field:Schema(description = "위도 (precision 이 DISTRICT 면 시군구 중심 근삿값)", nullable = true)
    val latitude: Double?,

    @field:Schema(description = "경도", nullable = true)
    val longitude: Double?,

    @field:Schema(description = "좌표 정확도 (EXACT 공고 좌표, DISTRICT 시군구 근삿값)", nullable = true)
    val locationPrecision: VolunteerLocationPrecision?,

    @field:Schema(description = "거리 (미터, 거리순 조회에서만)", nullable = true)
    val distanceMeters: Long?,

    @field:Schema(description = "가장 최근 회차가 올라온 때 (새 회차 표시용)")
    val lastPostedAt: LocalDateTime,

    @field:Schema(description = "북마크 여부 (로그인하지 않으면 false)")
    val isBookmarked: Boolean,
) {
    companion object {
        fun from(program: VolunteerProgram, isBookmarked: Boolean = false, distanceMeters: Long? = null) = VolunteerSummaryResponse(
            id = program.id!!,
            title = program.title,
            organization = VolunteerOrganizationSummary(program.organization.id!!, program.organization.name),
            category = program.category,
            status = program.status,
            region = program.region,
            sigungu = program.sigungu,
            place = program.place,
            recruitStartDate = program.recruitStartDate,
            recruitEndDate = program.knownRecruitEndDate,
            activityStartDate = program.activityStartDate,
            activityEndDate = program.activityEndDate,
            weekdays = program.weekdays?.let(Weekdays::parse)?.sorted(),
            timeSlots = program.timeSlots?.let(TimeSlot::parse)?.sorted(),
            recruitCount = program.recruitCount,
            appliedCount = program.appliedCount,
            openSessionCount = program.openPostingCount,
            tags = VolunteerTag.of(program.traits, program.online),
            eligibleFor = VolunteerEligibility.entries.filter(program.traits::allows),
            sources = program.sources,
            summary = program.summary,
            thumbnail = program.thumbnail,
            eventId = program.eventId,
            latitude = program.latitude,
            longitude = program.longitude,
            locationPrecision = program.locationPrecision,
            distanceMeters = distanceMeters,
            lastPostedAt = program.lastPostedAt,
            isBookmarked = isBookmarked,
        )
    }
}

@Schema(description = "봉사 기관 요약")
data class VolunteerOrganizationSummary(
    @field:Schema(description = "기관 ID (기관 상세·기관 구독에 쓴다)", example = "7")
    val id: Long,

    @field:Schema(description = "기관 이름", example = "서울대학교병원")
    val name: String,
)
