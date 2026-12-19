package duit.server.domain.volunteer.dto.admin

import duit.server.domain.common.quota.ExternalApi
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.entity.VolunteerSyncState
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotNull
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

@Schema(description = "봉사 수집 상태")
data class VolunteerSyncStatusResponse(
    val tasks: List<VolunteerSyncTaskStatus>,
    val quotas: List<ExternalApiUsageResponse>,
    @field:Schema(description = "출처별 마감 전 공고 수")
    val activePostings: Map<VolunteerSource, Long>,
    @field:Schema(description = "피드에 보이는 카드 수")
    val listedPrograms: Long,
    @field:Schema(description = "출처별 상세 읽기 대기 공고 수")
    val pendingDetails: Map<VolunteerSource, Int>,
)

data class VolunteerSyncTaskStatus(
    val task: VolunteerSyncTask,
    @field:Schema(description = "주기 (분)")
    val intervalMinutes: Long,
    val lastStartedAt: LocalDateTime?,
    val lastSucceededAt: LocalDateTime?,
    val lastFailedAt: LocalDateTime?,
    val lastError: String?,
) {
    companion object {
        fun of(task: VolunteerSyncTask, interval: Duration, state: VolunteerSyncState?) = VolunteerSyncTaskStatus(
            task = task,
            intervalMinutes = interval.toMinutes(),
            lastStartedAt = state?.lastStartedAt,
            lastSucceededAt = state?.lastSucceededAt,
            lastFailedAt = state?.lastFailedAt,
            lastError = state?.lastError,
        )
    }
}

data class ExternalApiUsageResponse(
    val api: ExternalApi,
    val date: LocalDate,
    val callCount: Int,
    @field:Schema(description = "하루에 쓰는 몫 (공급자 한도의 90%)")
    val budget: Int,
    val dailyLimit: Int,
    @field:Schema(description = "공급자가 한도 초과로 막아 이때까지 부르지 않는다", nullable = true)
    val blockedUntil: LocalDateTime?,
)

data class VolunteerHiddenRequest(
    @field:NotNull
    @field:Schema(description = "숨김 여부", example = "true")
    val hidden: Boolean?,
)

data class VolunteerCategoryRequest(
    @field:Schema(description = "고정할 분류. null 이면 고정을 풀고 규칙 분류로 돌아간다", nullable = true, example = "NURSING")
    val category: VolunteerCategory?,
)

data class VolunteerMergeRequest(
    @field:NotNull
    @field:Schema(description = "합쳐 남길 카드 ID (경로의 카드는 공고·북마크를 옮긴 뒤 지운다)", example = "1024")
    val targetProgramId: Long?,
)

@Schema(description = "관리자용 카드 요약 (숨긴 카드도 보인다)")
data class VolunteerAdminProgramResponse(
    val id: Long,
    val title: String,
    val organizationName: String,
    val category: VolunteerCategory,
    val categoryOverridden: Boolean,
    val status: VolunteerStatus,
    val hidden: Boolean,
    val listed: Boolean,
    val sources: List<VolunteerSource>,
    val eventId: Long?,
    val recruitEndDate: LocalDate?,
    val openSessionCount: Int,
    @field:Schema(description = "찾은 방법 (URL: 링크의 공고 번호, TITLE: 제목·기관)")
    val matchedBy: String? = null,
) {
    companion object {
        fun from(program: VolunteerProgram, matchedBy: String? = null) = VolunteerAdminProgramResponse(
            id = program.id!!,
            title = program.title,
            organizationName = program.organization.name,
            category = program.category,
            categoryOverridden = program.categoryOverride != null,
            status = program.status,
            hidden = program.hidden,
            listed = program.listed,
            sources = program.sources,
            eventId = program.eventId,
            recruitEndDate = program.knownRecruitEndDate,
            openSessionCount = program.openPostingCount,
            matchedBy = matchedBy,
        )
    }
}
