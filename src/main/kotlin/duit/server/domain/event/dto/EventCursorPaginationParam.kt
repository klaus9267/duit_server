package duit.server.domain.event.dto

import duit.server.domain.common.dto.pagination.PaginationField
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import org.springframework.format.annotation.DateTimeFormat
import java.time.LocalDate

/**
 * Event API v2 커서 기반 페이지네이션 파라미터
 *
 * @property cursor Base64로 인코딩된 커서 (첫 페이지는 null)
 * @property size 페이지 크기 (1~100, 기본값: 10)
 * @property field 정렬 필드 (기본값: CREATED_AT)
 * @property types 옛 앱의 행사 유형 필터. 대체 유형(legacyCode)이 이 값인 유형도 나온다
 * @property typeCodes 행사 유형 코드 필터 (GET /api/v1/event-types). 고른 유형만 나온다
 * @property status 이벤트 상태 필터 (statusGroup과 둘 중 하나만 사용)
 * @property statusGroup 이벤트 상태 그룹 필터 (status와 둘 중 하나만 사용, 기본값: ACTIVE)
 * @property bookmarked 북마크한 이벤트만 조회 (기본값: false)
 * @property eventDateFrom·eventDateTo 행사일 범위 (선택, 행사 기간과 겹치는 행사. 행사 기간이 없는 행사는 제외)
 * @property recruitmentDateFrom·recruitmentDateTo 모집일 범위 (선택, 모집 기간과 겹치는 행사)
 */
@Schema(description = "Event API v2 커서 기반 페이지네이션 파라미터")
data class EventCursorPaginationParam(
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
- CREATED_AT: 등록일 (최신순)
- START_DATE: 시작일 (임박순/종료순 - 상태에 따라 동적 변경). 행사 기간이 없는 행사는 제외
- RECRUITMENT_DEADLINE: 모집 마감일 (임박순/종료순 - 상태에 따라 동적 변경). 모집 마감일이 없는 행사는 제외
- VIEW_COUNT: 조회수 (많은순)
- ID: ID (최신순)""",
        example = "CREATED_AT"
    )
    @get:Schema(defaultValue = "CREATED_AT")
    val field: PaginationField = PaginationField.CREATED_AT,

    @get:Parameter(
        description = "[Deprecated: typeCodes 사용] 유형 11개가 박혀 있는 옛 앱의 유형 필터. 옛 앱에서 이 유형으로 보이는 행사(대체 유형이 이 값인 유형)도 함께 나온다. 모르는 값은 건너뛴다",
        deprecated = true
    )
    val types: List<String>? = null,

    @get:Parameter(description = "행사 유형 코드 필터 (GET /api/v1/event-types 의 code, 다중 선택). 고른 유형의 행사만 나온다. 모르는 코드는 건너뛴다")
    val typeCodes: List<String>? = null,

    @get:Parameter(description = "이벤트 상태 (statusGroup과 둘 중 하나만 사용). PENDING 은 관리자 로그인이나 API 키 필요")
    val status: EventStatus? = null,

    @get:Parameter(
        description = "이벤트 상태 그룹 (status와 둘 중 하나만 사용). PENDING 은 관리자 로그인이나 API 키 필요",
        example = "ACTIVE"
    )
    @get:Schema(defaultValue = "ACTIVE")
    var statusGroup: EventStatusGroup? = null,

    @get:Parameter(
        description = "북마크한 이벤트만 조회 (로그인 필요)",
        example = "false"
    )
    @get:Schema(defaultValue = "false")
    val bookmarked: Boolean = false,

    @get:Parameter(description = "검색 키워드 (행사 제목 또는 주최자명 부분 검색, 여러 주최 중 하나라도 일치)")
    val searchKeyword: String? = null,

    @get:Parameter(description = "주최자 ID (특정 주최자의 행사만 조회)")
    val hostId: Long? = null,

    @get:Parameter(
        description = "행사일 범위 시작 (yyyy-MM-dd, 이 날 포함). 행사 기간(시작일~종료일, 종료일이 없으면 시작일)이 범위와 겹치는 행사만 조회. 행사 기간이 없는 행사는 제외. eventDateTo 만 쓰거나 둘 다 생략 가능",
        example = "2026-11-01"
    )
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    val eventDateFrom: LocalDate? = null,

    @get:Parameter(description = "행사일 범위 끝 (yyyy-MM-dd, 이 날 포함)", example = "2026-11-30")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    val eventDateTo: LocalDate? = null,

    @get:Parameter(
        description = """모집일 범위 시작 (yyyy-MM-dd, 이 날 포함). 모집 기간이 범위와 겹치는 행사만 조회. recruitmentDateTo 만 쓰거나 둘 다 생략 가능
- 모집 시작일·마감일 모두 있음: 시작일~마감일
- 마감일만 있음: 마감일까지
- 마감일 없음: 행사 시작 시각까지 (모집 시작일도 없으면 시작은 제한 없음)""",
        example = "2026-11-01"
    )
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    val recruitmentDateFrom: LocalDate? = null,

    @get:Parameter(description = "모집일 범위 끝 (yyyy-MM-dd, 이 날 포함)", example = "2026-11-30")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    val recruitmentDateTo: LocalDate? = null,
) {
    init {
        require(status == null || statusGroup == null) {
            "status, statusGroup 하나만 입력 가능합니다"
        }

        if (status == null && statusGroup == null) {
            statusGroup = EventStatusGroup.ACTIVE
        }

        require(size in 1..100) {
            "size는 1 이상 100 이하여야 합니다 (현재: $size)"
        }

        require(eventDateFrom == null || eventDateTo == null || !eventDateFrom.isAfter(eventDateTo)) {
            "eventDateFrom 은 eventDateTo 보다 늦을 수 없습니다"
        }

        require(recruitmentDateFrom == null || recruitmentDateTo == null || !recruitmentDateFrom.isAfter(recruitmentDateTo)) {
            "recruitmentDateFrom 은 recruitmentDateTo 보다 늦을 수 없습니다"
        }
    }

    /**
     * 유형 필터를 실제 유형 코드로 바꾼 조회 조건 (EventTypeResolver.filter 결과). 이렇게 바꾼 뒤에만 조회·캐시 키에 쓴다:
     * 옛 앱의 types 와 새 앱의 typeCodes 가 같은 행사를 고르면 캐시도 같이 쓴다
     */
    fun withResolvedTypes(resolvedTypeCodes: Set<String>?): EventCursorPaginationParam =
        copy(types = null, typeCodes = resolvedTypeCodes?.sorted())

    fun requestsPending(): Boolean = status == EventStatus.PENDING || statusGroup == EventStatusGroup.PENDING

    fun eventDateRange(): DateRangeFilter = DateRangeFilter(eventDateFrom, eventDateTo)

    fun recruitmentDateRange(): DateRangeFilter = DateRangeFilter(recruitmentDateFrom, recruitmentDateTo)

    /**
     * Spring @Cacheable 캐시 키 생성
     * 패턴: {field}:{statusFilter}:{types}:{size}:{cursor}, 주최 필터가 있으면 {field}:h{hostId}:… (D-026)
     * 날짜 범위 필터는 있을 때만 붙인다 (e{행사일}:r{모집일}:)
     * 유형은 [withResolvedTypes] 로 바꾼 코드(정렬됨)이고, 거르지 않으면 `*` 다. 유형 코드는 영문 대문자로 시작해서
     * 어떤 코드(관리자가 `ALL` 을 만들어도)도 `*` 와 겹치지 않는다
     */
    fun cacheKey(): String {
        check(types == null) { "유형 필터(types)는 withResolvedTypes 로 코드로 바꾼 뒤 캐시 키를 만든다" }
        val fieldStr = field.name.lowercase()
        val statusFilter = when {
            status != null -> "s:${status.name.lowercase()}"
            statusGroup != null -> "sg:${statusGroup!!.name.lowercase()}"
            else -> "sg:active"
        }
        val typesStr = typeCodes?.joinToString(",") ?: "*"
        val cursorStr = cursor ?: "first"
        val hostStr = hostId?.let { "h$it:" } ?: ""
        val dateStr = listOf("e" to eventDateRange(), "r" to recruitmentDateRange())
            .filterNot { (_, range) -> range.isUnbounded }
            .joinToString("") { (prefix, range) -> "$prefix${range.cacheKey()}:" }
        return "$fieldStr:$hostStr$dateStr$statusFilter:$typesStr:$size:$cursorStr"
    }
}
