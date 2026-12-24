package duit.server.domain.job.dto

import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EducationLevel
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.SalaryType
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.job.service.UtmkProjection
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import kotlin.math.ceil

@Schema(description = "채용공고 커서 기반 페이지네이션 파라미터")
data class JobPostingCursorPaginationParam(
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

    @get:Parameter(description = """근무 지역 필터 (다중 선택 가능)
- SEOUL: 서울
- BUSAN: 부산
- DAEGU: 대구
- INCHEON: 인천
- GWANGJU: 광주
- DAEJEON: 대전
- ULSAN: 울산
- SEJONG: 세종
- GYEONGGI: 경기
- GANGWON: 강원
- CHUNGBUK: 충북
- CHUNGNAM: 충남
- JEONBUK: 전북
- JEONNAM: 전남
- GYEONGBUK: 경북
- GYEONGNAM: 경남
- JEJU: 제주
- ETC: 기타""")
    val workRegions: List<WorkRegion>? = null,

    @get:Parameter(description = """고용 형태 필터 (다중 선택 가능)
- FULL_TIME: 정규직
- CONTRACT: 계약직
- PART_TIME: 파트타임 (고용24 시간선택제 포함. 시간선택제 정규직·계약직은 FULL_TIME·CONTRACT 에도 나온다)
- DISPATCH: 파견직
- INTERN: 인턴
- ETC: 기타""")
    val employmentTypes: List<EmploymentType>? = null,

    @get:Parameter(description = """학력 필터 (단일 선택)
- NONE: 학력무관
- HIGH_SCHOOL: 고졸
- ASSOCIATE: 전문대졸
- BACHELOR: 4년제졸
- MASTER: 석사졸
- DOCTOR: 박사졸""")
    val educationLevel: EducationLevel? = null,

    @get:Parameter(description = """급여 유형 필터 (단일 선택)
- ANNUAL: 연봉
- MONTHLY: 월급
- HOURLY: 시급
- DAILY: 일급""")
    val salaryType: SalaryType? = null,

    @get:Parameter(description = """마감 유형 필터 (다중 선택 가능)
- FIXED: 마감일
- ON_HIRE: 채용시
- ONGOING: 상시""")
    val closeTypes: List<CloseType>? = null,

    @get:Parameter(description = "검색 키워드 (공고 제목 + 회사명 검색)")
    val searchKeyword: String? = null,

    @get:Parameter(description = "이 회사의 공고만 조회 (회사 상세의 진행 중 공고)", example = "42")
    val companyId: Long? = null,

    @get:Parameter(
        description = "북마크한 공고만 조회 (로그인 필요)",
        example = "false"
    )
    @get:Schema(defaultValue = "false")
    val bookmarked: Boolean = false,

    @get:Parameter(
        description = "기준 위치 위도 (WGS84, 대한민국 범위). longitude 와 함께 보내면 거리순 정렬·반경 필터·응답의 distanceKm 에 쓴다. 위치 조건을 쓰면 근무지 좌표를 찾은 공고만 조회된다",
        example = "37.5665"
    )
    val latitude: Double? = null,

    @get:Parameter(description = "기준 위치 경도 (WGS84, 대한민국 범위)", example = "126.9780")
    val longitude: Double? = null,

    @get:Parameter(description = "반경(km, 0.1~100). latitude·longitude 가 필요하다. 0.1km 단위로 올린다", example = "5")
    val radiusKm: Double? = null,
) {
    init {
        require(size in 1..100) {
            "size는 1 이상 100 이하여야 합니다 (현재: $size)"
        }

        require((latitude == null) == (longitude == null)) { "latitude 와 longitude 는 함께 보내야 합니다" }
        if (latitude != null && longitude != null) requireInKorea(latitude, longitude, "latitude·longitude")

        radiusKm?.let {
            require(latitude != null) { "radiusKm 은 latitude·longitude 와 함께 써야 합니다" }
            require(it in 0.1..100.0) { "radiusKm 은 0.1 이상 100 이하여야 합니다 (현재: $it)" }
        }

        require(field != JobPostingSortField.DISTANCE || latitude != null) {
            "거리순 정렬(DISTANCE)에는 latitude·longitude 가 필요합니다"
        }
    }

    fun locationQuery(): JobPostingLocationQuery? {
        if (latitude == null || longitude == null) return null
        return JobPostingLocationQuery(
            origin = LocationPrecision.snap(UtmkProjection.fromWgs84(latitude, longitude)),
            radiusMeters = radiusKm?.let { ceil(it * 1000 / LocationPrecision.METERS).toLong() * LocationPrecision.METERS },
        )
    }

    private fun requireInKorea(latitude: Double, longitude: Double, name: String) {
        require(latitude in KOREA_LATITUDE && longitude in KOREA_LONGITUDE) {
            "$name 은 대한민국 범위의 WGS84 좌표여야 합니다"
        }
    }

    companion object {
        // UTM-K 가 맞는 범위 (제주·독도 포함)
        private val KOREA_LATITUDE = 32.0..39.5
        private val KOREA_LONGITUDE = 123.5..132.5
    }
}
