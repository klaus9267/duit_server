package duit.server.domain.job.dto

import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EducationLevel
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.FacilityType
import duit.server.domain.job.entity.JobCareer
import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.entity.SalaryType
import duit.server.domain.job.entity.WorkRegion
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "채용공고 커서 기반 페이지네이션 파라미터")
class JobPostingCursorPaginationParam(
    @get:Parameter(description = "다음 페이지 커서 (Base64 인코딩). 첫 페이지는 null")
    val cursor: String? = null,

    @get:Parameter(
        description = "페이지 크기 (1~100)",
        example = "10"
    )
    @get:Schema(minimum = "1", maximum = "100", defaultValue = "10")
    val size: Int = 10,

    @get:Parameter(
        description = """정렬 필드
- CREATED_AT: 최신 등록순 (기본값)
- EXPIRES_AT: 마감 임박순 (마감일 없는 공고는 마지막)
- SALARY: 환산 연간 급여 높은순 (미공개 공고는 마지막)
- DISTANCE: 기준 위치에서 가까운 순 (latitude·longitude 필요, 100m 단위로 묶고 같은 구간 안은 최신 공고순)""",
        example = "CREATED_AT"
    )
    @get:Schema(defaultValue = "CREATED_AT")
    val field: JobPostingSortField = JobPostingSortField.CREATED_AT,

    workRegions: List<WorkRegion>? = null,
    employmentTypes: List<EmploymentType>? = null,
    educationLevel: EducationLevel? = null,
    salaryType: SalaryType? = null,
    closeTypes: List<CloseType>? = null,
    facilityTypes: List<FacilityType>? = null,
    careers: List<JobCareer>? = null,
    shifts: List<JobShiftTime>? = null,
    searchKeyword: String? = null,
    companyId: Long? = null,
    bookmarked: Boolean = false,
    latitude: Double? = null,
    longitude: Double? = null,
    radiusKm: Double? = null,
) : JobPostingFilterParam(
    workRegions = workRegions,
    employmentTypes = employmentTypes,
    educationLevel = educationLevel,
    salaryType = salaryType,
    closeTypes = closeTypes,
    facilityTypes = facilityTypes,
    careers = careers,
    shifts = shifts,
    searchKeyword = searchKeyword,
    companyId = companyId,
    bookmarked = bookmarked,
    latitude = latitude,
    longitude = longitude,
    radiusKm = radiusKm,
) {
    init {
        require(size in 1..100) {
            "size는 1 이상 100 이하여야 합니다 (현재: $size)"
        }

        require(field != JobPostingSortField.DISTANCE || latitude != null) {
            "거리순 정렬(DISTANCE)에는 latitude·longitude 가 필요합니다"
        }
    }
}
