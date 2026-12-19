package duit.server.domain.volunteer.dto

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEligibility
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.format.annotation.DateTimeFormat
import java.time.DayOfWeek
import java.time.LocalDate

@Schema(description = "봉사 피드 조회 파라미터")
data class VolunteerFeedParam(
    @get:Parameter(description = "다음 페이지 커서 (응답의 pageInfo.nextCursor). 첫 페이지는 비운다")
    val cursor: String? = null,

    @get:Parameter(description = "페이지 크기 (1~50)", example = "20")
    @get:Schema(minimum = "1", maximum = "50", defaultValue = "20")
    val size: Int = DEFAULT_SIZE,

    @get:Parameter(
        description = """정렬
- DEADLINE: 마감 임박순 (기본. 마감일을 모르는 카드는 맨 뒤)
- LATEST: 최근 등록순 (새 회차가 올라오면 앞으로)
- DISTANCE: 가까운 순 (latitude, longitude 필요. 좌표를 모르는 카드는 빠진다)""",
        example = "DEADLINE",
    )
    @get:Schema(defaultValue = "DEADLINE")
    val sort: VolunteerSort = VolunteerSort.DEADLINE,

    @get:Parameter(description = "기준 위도 (DISTANCE)", example = "37.5796")
    val latitude: Double? = null,

    @get:Parameter(description = "기준 경도 (DISTANCE)", example = "126.9990")
    val longitude: Double? = null,

    @get:Parameter(description = "반경 km (DISTANCE, 1~100, 기본 20)", example = "20")
    val radiusKm: Double = DEFAULT_RADIUS_KM,

    @get:Parameter(
        description = """분류 (다중 선택. 비우면 간호 역량·병원·보건 현장·건강 캠페인)
- NURSING, MEDICAL_SITE, HEALTH_CAMPAIGN, CARE, OTHER""",
    )
    val categories: List<VolunteerCategory>? = null,

    @get:Parameter(
        description = """지원 자격 (기본 ALL)
- ALL: 상관없음
- NURSING_STUDENT: 간호학생이 지원할 수 있는 봉사만 (면허가 있어야 하는 봉사 제외)
- NURSE: 간호사가 지원할 수 있는 봉사만 (학생만 받는 봉사 제외)""",
        example = "NURSING_STUDENT",
    )
    @get:Schema(defaultValue = "ALL")
    val eligibility: VolunteerEligibility = VolunteerEligibility.ALL,

    @get:Parameter(description = "지역 (다중 선택)")
    val regions: List<WorkRegion>? = null,

    @get:Parameter(description = "시군구 (regions 를 하나만 골랐을 때)", example = "종로구")
    val sigungu: String? = null,

    @get:Parameter(description = "활동할 수 있는 날 (yyyy-MM-dd, 다중 선택, 최대 31일). 이 중 하루라도 활동하는 봉사만. 활동 기간을 모르는 봉사는 빠진다")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    val dates: List<LocalDate>? = null,

    @get:Parameter(description = "활동 요일 (다중 선택, MONDAY~SUNDAY). 요일을 모르는 봉사는 빠진다")
    val weekdays: List<DayOfWeek>? = null,

    @get:Parameter(description = "활동 시간대 (다중 선택, MORNING·AFTERNOON·EVENING). 시간을 모르는 봉사는 빠진다")
    val timeSlots: List<TimeSlot>? = null,

    @get:Parameter(description = "비대면만 (true) / 대면만 (false). 비우면 모두")
    val online: Boolean? = null,

    @get:Parameter(description = "검색어 (제목·기관 이름, 2~50자)")
    val keyword: String? = null,

    @get:Parameter(description = "기관 ID")
    val organizationId: Long? = null,

    @get:Parameter(description = "모집 예정도 함께 (기본 true). false 면 모집 중만")
    @get:Schema(defaultValue = "true")
    val includeUpcoming: Boolean = true,
) {
    init {
        require(size in 1..MAX_SIZE) { "size 는 1~$MAX_SIZE 사이여야 합니다" }
        require(radiusKm in 1.0..MAX_RADIUS_KM) { "radiusKm 는 1~${MAX_RADIUS_KM.toInt()} 사이여야 합니다" }
        require(dates.orEmpty().size <= MAX_DATES) { "dates 는 ${MAX_DATES}일까지 고를 수 있습니다" }
        require(sigungu == null || regions?.size == 1) { "sigungu 는 regions 를 하나만 골랐을 때 쓸 수 있습니다" }
        require(keyword == null || keyword.trim().length in 2..50) { "검색어는 2~50자로 입력해 주세요" }
        if (sort == VolunteerSort.DISTANCE) {
            require(latitude != null && longitude != null) { "거리순은 latitude, longitude 가 필요합니다" }
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "좌표가 올바르지 않습니다" }
        }
    }

    fun toCondition() = VolunteerFeedCondition(
        categories = categories?.toSet()?.takeIf { it.isNotEmpty() } ?: VolunteerCategory.DEFAULT_FEED,
        eligibility = eligibility,
        regions = regions.orEmpty().toSet(),
        sigungu = sigungu?.trim()?.takeIf(String::isNotEmpty),
        dates = dates.orEmpty().distinct(),
        weekdays = weekdays.orEmpty().toSet(),
        timeSlots = timeSlots.orEmpty().toSet(),
        online = online,
        keyword = keyword?.trim(),
        organizationId = organizationId,
        includeUpcoming = includeUpcoming,
    )

    fun origin(): VolunteerOrigin? =
        if (latitude != null && longitude != null) VolunteerOrigin(latitude, longitude, radiusKm) else null

    companion object {
        const val DEFAULT_SIZE = 20
        const val MAX_SIZE = 50
        const val DEFAULT_RADIUS_KM = 20.0
        const val MAX_RADIUS_KM = 100.0
        const val MAX_DATES = 31
    }
}
