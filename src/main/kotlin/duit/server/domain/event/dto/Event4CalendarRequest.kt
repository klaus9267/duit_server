package duit.server.domain.event.dto

import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.time.YearMonth

data class Event4CalendarRequest(
    @get:Parameter(description = "조회 월 (1~12)", example = "12")
    @field:Min(value = 1, message = "월은 1 이상이어야 합니다")
    @field:Max(value = 12, message = "월은 12 이하여야 합니다")
    val month: Int,

    @get:Parameter(description = "조회 연도", example = "2026")
    @field:Min(value = 1900, message = "연도는 1900 이상이어야 합니다")
    @field:Max(value = 2100, message = "연도는 2100 이하여야 합니다")
    val year: Int,

    @get:Parameter(description = "[Deprecated: typeCode 사용] 옛 앱의 행사 유형 필터. 옛 앱에서 이 유형으로 보이는 행사도 함께 나온다. 생략하면 전체", deprecated = true)
    val type: String? = null,

    @get:Parameter(description = "행사 유형 코드 필터 (GET /api/v1/event-types 의 code). 생략하면 전체")
    val typeCode: String? = null,

    @get:Parameter(
        description = """북마크한 행사만 조회 (기본값: true)
- true: 로그인 필요. 내가 북마크한 행사만
- false: 승인된 행사 전체. 로그인하지 않아도 되고, 로그인하면 isBookmarked 가 채워진다""",
        example = "true"
    )
    @get:Schema(defaultValue = "true")
    val bookmarked: Boolean = true,
) {
    fun yearMonth(): YearMonth = YearMonth.of(year, month)
}
