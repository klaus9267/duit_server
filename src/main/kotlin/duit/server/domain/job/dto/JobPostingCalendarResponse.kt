package duit.server.domain.job.dto

import duit.server.domain.job.entity.SourceType
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "달력용 채용공고. 등록일과 마감일에 각각 표시한다")
data class JobPostingCalendarResponse(
    @Schema(description = "채용공고 ID. 상세는 GET /api/v1/job-postings/{id}", example = "1")
    val id: Long,

    @Schema(description = "구인제목", example = "병동 간호사 모집")
    val wantedTitle: String?,

    @Schema(description = "회사명", example = "테스트병원")
    val corpNm: String?,

    @Schema(description = "수집 출처", example = "WORK24")
    val sourceType: SourceType,

    @Schema(description = "접수마감일 원문. 채용시까지·상시 공고는 그 문구가 들어 있다", example = "2026-12-20")
    val receiptCloseDt: String?,

    @Schema(description = "등록 시각. 달력의 첫 번째 날짜 (잡알리오는 공고 시작일, 병원 채용 페이지는 게시일)", example = "2026-12-01T00:00:00")
    val postedAt: LocalDateTime,

    @Schema(description = "접수 마감 시각. 달력의 두 번째 날짜. 채용시까지·상시 공고는 null", example = "2026-12-20T00:00:00")
    val expiresAt: LocalDateTime?,

    @Schema(description = "현재 사용자의 북마크 여부", example = "false")
    val isBookmarked: Boolean = false,
)
