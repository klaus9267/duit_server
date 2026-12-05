package duit.server.domain.job.dto

import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import java.time.YearMonth

@Schema(description = "채용공고 달력 조회 파라미터")
data class JobPostingCalendarRequest(
    @get:Parameter(description = "조회 연도", example = "2026")
    @field:Min(value = 1900, message = "연도는 1900 이상이어야 합니다")
    @field:Max(value = 2100, message = "연도는 2100 이하여야 합니다")
    val year: Int,

    @get:Parameter(description = "조회 월 (1~12)", example = "12")
    @field:Min(value = 1, message = "월은 1 이상이어야 합니다")
    @field:Max(value = 12, message = "월은 12 이하여야 합니다")
    val month: Int,

    @get:Parameter(
        description = """북마크한 공고만 조회 (기본값: false, 목록 API 와 같음)
- false: 공고 전체. 로그인하지 않아도 되고, 로그인하면 isBookmarked 가 채워진다
- true: 로그인 필요. 내가 북마크한 공고만""",
        example = "false"
    )
    @get:Schema(defaultValue = "false")
    val bookmarked: Boolean = false,
) {
    fun yearMonth(): YearMonth = YearMonth.of(year, month)
}
