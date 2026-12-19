package duit.server.domain.volunteer.dto

import duit.server.domain.event.dto.EventResponse
import duit.server.domain.volunteer.entity.VolunteerEnrichment
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.entity.Weekdays
import io.swagger.v3.oas.annotations.media.Schema
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@Schema(description = "봉사 상세")
data class VolunteerDetailResponse(
    @field:Schema(description = "카드 (목록과 같은 값)")
    val summary: VolunteerSummaryResponse,

    @field:Schema(description = "주소 (대표 회차)", nullable = true)
    val address: String?,

    @field:Schema(description = "기관 대표 연락처 (담당자 개인 연락처는 주지 않는다)", nullable = true)
    val phone: String?,

    @field:Schema(description = "모집 안내 본문 (대표 회차, 평문. 이메일은 [이메일] 로 가린다)", nullable = true)
    val content: String?,

    @field:Schema(description = "본문이 출처에서 잘려 왔다 (전체는 applyUrl 에서)")
    val contentTruncated: Boolean,

    @field:Schema(description = "자격 요건", nullable = true)
    val requirements: String?,

    @field:Schema(description = "봉사 대상 (누구를 돕는지)", nullable = true)
    val targetGroup: String?,

    @field:Schema(description = "사전 교육", nullable = true)
    val preTraining: String?,

    @field:Schema(description = "나이 제한 (최소)", nullable = true)
    val minAge: Int?,

    @field:Schema(description = "나이 제한 (최대)", nullable = true)
    val maxAge: Int?,

    @field:Schema(description = "성별 제한 (예: 무관, 여자)", nullable = true)
    val gender: String?,

    @field:Schema(description = "AI 정리 (아직 없으면 null)", nullable = true)
    val ai: VolunteerAiResponse?,

    @field:Schema(description = "회차 (모집 중·예정 먼저, 마감이 가까운 순. 지난 회차는 기관의 모집 이력이다)")
    val sessions: List<VolunteerSessionResponse>,

    @field:Schema(description = "DU-IT 행사 (DU-IT 에 올라온 봉사면)", nullable = true)
    val event: EventResponse?,
)

@Schema(description = "회차 — 출처 공고 한 건")
data class VolunteerSessionResponse(
    @field:Schema(description = "출처 (V1365, VMS)", example = "V1365")
    val source: VolunteerSource,

    @field:Schema(description = "출처 공고 번호", example = "3516760")
    val sourceId: String,

    @field:Schema(description = "회차 제목")
    val title: String,

    @field:Schema(description = "모집 상태", example = "OPEN")
    val status: VolunteerStatus,

    @field:Schema(description = "모집 시작일", nullable = true)
    val recruitStartDate: LocalDate?,

    @field:Schema(description = "모집 마감일", nullable = true)
    val recruitEndDate: LocalDate?,

    @field:Schema(description = "활동 시작일", nullable = true)
    val activityStartDate: LocalDate?,

    @field:Schema(description = "활동 종료일", nullable = true)
    val activityEndDate: LocalDate?,

    @field:Schema(description = "활동 시작 시각", nullable = true)
    val activityStartTime: LocalTime?,

    @field:Schema(description = "활동 종료 시각", nullable = true)
    val activityEndTime: LocalTime?,

    @field:Schema(description = "활동 요일", nullable = true)
    val weekdays: List<DayOfWeek>?,

    @field:Schema(description = "활동 주기 (VMS 원문, 예: 매주 화요일)", nullable = true)
    val scheduleText: String?,

    @field:Schema(description = "봉사 장소", nullable = true)
    val place: String?,

    @field:Schema(description = "모집 인원", nullable = true)
    val recruitCount: Int?,

    @field:Schema(description = "신청 인원", nullable = true)
    val appliedCount: Int?,

    @field:Schema(description = "신청 링크 (1365·VMS 공고 페이지)")
    val applyUrl: String,
) {
    companion object {
        fun from(posting: VolunteerPosting) = VolunteerSessionResponse(
            source = posting.source,
            sourceId = posting.sourceId,
            title = posting.title,
            status = posting.status,
            recruitStartDate = posting.recruitStartDate,
            recruitEndDate = posting.recruitEndDate,
            activityStartDate = posting.activityStartDate,
            activityEndDate = posting.activityEndDate,
            activityStartTime = posting.activityStartTime,
            activityEndTime = posting.activityEndTime,
            weekdays = posting.weekdays?.let(Weekdays::parse)?.sorted(),
            scheduleText = posting.scheduleText,
            place = posting.place,
            recruitCount = posting.recruitCount,
            appliedCount = posting.appliedCount,
            applyUrl = posting.sourceUrl,
        )
    }
}

@Schema(description = "AI 가 공고 본문을 읽고 정리한 것. 출처 본문이 바뀌면 다시 만든다")
data class VolunteerAiResponse(
    @field:Schema(description = "한 줄 요약")
    val summary: String,

    @field:Schema(description = "정리 (마크다운: 하는 일, 자격, 준비물, 혜택 등)")
    val details: String,

    @field:Schema(description = "지원 자격을 판단한 본문 근거", nullable = true)
    val eligibilityEvidence: String?,
) {
    companion object {
        fun from(enrichment: VolunteerEnrichment) = VolunteerAiResponse(
            summary = enrichment.summary,
            details = enrichment.details,
            eligibilityEvidence = enrichment.eligibilityEvidence,
        )
    }
}
