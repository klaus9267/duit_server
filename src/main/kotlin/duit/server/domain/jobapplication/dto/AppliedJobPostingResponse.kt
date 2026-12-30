package duit.server.domain.jobapplication.dto

import duit.server.domain.job.dto.SelectionScheduleResponse
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.repository.JobPostingDetailRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "지원 일정에 있는 공고")
data class AppliedJobPostingResponse(
    @field:Schema(description = "채용공고 ID. jobApplications 의 key 와 같다", example = "42")
    val id: Long,

    @field:Schema(description = "기관 이름. 모르면 null", example = "가람대학교병원", nullable = true)
    val companyName: String?,

    @field:Schema(description = "공고 제목", example = "2027년 신규 간호사 채용", nullable = true)
    val title: String?,

    @field:Schema(description = "진행 중인지. 마감하거나 내려갔으면 false", example = "true")
    val isActive: Boolean,

    @field:Schema(description = "마감 시각. 채용시까지·상시면 null", example = "2027-01-05T23:59:59", nullable = true)
    val expiresAt: LocalDateTime?,

    @field:Schema(description = "수집 출처. 원문은 채용공고 상세와 같은 방법으로 연다 (고용24는 wantedAuthNo, 그 밖은 dtlRecrContUrl)", example = "HOSPITAL")
    val sourceType: SourceType,

    @field:Schema(description = "출처 공고 식별자", example = "K120612512270001")
    val wantedAuthNo: String,

    @field:Schema(description = "공고 원문 주소", example = "https://example.com/recruit/42", nullable = true)
    val dtlRecrContUrl: String?,

    @field:Schema(
        description = "이 공고가 아직 진행 중인 것을 마지막으로 확인한 시각. 내려간 공고이거나 아직 확인한 적이 없으면 null",
        example = "2026-12-27T10:30:00",
        nullable = true,
    )
    val checkedAt: LocalDateTime?,

    @field:Schema(description = "공고에 지금 적힌 전형 일정. 읽은 날짜가 없으면 null", nullable = true)
    val selectionSchedule: SelectionScheduleResponse?,
) {
    companion object {
        fun from(row: JobPostingDetailRow): AppliedJobPostingResponse = row.jobPosting.let { posting ->
            AppliedJobPostingResponse(
                id = posting.id!!,
                companyName = posting.company?.corpNm,
                title = posting.wantedTitle,
                isActive = posting.isActive,
                expiresAt = posting.expiresAt,
                sourceType = posting.sourceType,
                wantedAuthNo = posting.wantedAuthNo,
                dtlRecrContUrl = posting.dtlRecrContUrl,
                checkedAt = row.sourceCheckedAt.takeIf { posting.isActive },
                selectionSchedule = SelectionScheduleResponse.of(posting),
            )
        }
    }
}
