package duit.server.domain.volunteer.dto.admin

import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEnrichment
import duit.server.domain.volunteer.entity.VolunteerPosting
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

@Schema(description = "AI 정리를 기다리는 본문. 같은 본문(contentKey)은 한 번만 준다 — 결과를 contentKey 로 캐시하면 회차가 바뀌어도 다시 부르지 않는다")
data class VolunteerEnrichmentTask(
    @field:Schema(description = "본문 키 (기관·제목 키·회차 표현을 지운 본문의 SHA-256)")
    val contentKey: String,

    @field:Schema(description = "기관 이름")
    val organizationName: String,

    @field:Schema(description = "제목")
    val title: String,

    @field:Schema(description = "규칙 분류", example = "NURSING")
    val category: VolunteerCategory,

    @field:Schema(description = "활동 분야 (출처 값)", nullable = true)
    val serviceField: String?,

    @field:Schema(description = "모집 안내 본문 (평문)", nullable = true)
    val content: String?,

    @field:Schema(description = "자격 요건", nullable = true)
    val requirements: String?,

    @field:Schema(description = "봉사 대상", nullable = true)
    val targetGroup: String?,

    @field:Schema(description = "사전 교육", nullable = true)
    val preTraining: String?,

    @field:Schema(description = "나이 제한", nullable = true)
    val minAge: Int?,

    @field:Schema(description = "나이 제한", nullable = true)
    val maxAge: Int?,
) {
    companion object {
        fun from(posting: VolunteerPosting) = VolunteerEnrichmentTask(
            contentKey = posting.contentKey!!,
            organizationName = posting.organizationName,
            title = posting.title,
            category = posting.category,
            serviceField = posting.serviceField,
            content = posting.content,
            requirements = posting.requirements,
            targetGroup = posting.targetGroup,
            preTraining = posting.preTraining,
            minAge = posting.minAge,
            maxAge = posting.maxAge,
        )
    }
}

@Schema(description = "AI 정리 결과 묶음")
data class VolunteerEnrichmentBatchRequest(
    @field:Valid
    @field:Size(min = 1, max = 100, message = "한 번에 1~100건까지 보낼 수 있습니다")
    val items: List<VolunteerEnrichmentRequest>,
)

@Schema(description = "AI 정리 결과. 판단하지 못한 자격 값은 null 로 둔다 (규칙 분류 값을 쓴다)")
data class VolunteerEnrichmentRequest(
    @field:NotBlank
    @field:Size(min = 64, max = 64, message = "contentKey 는 64자입니다")
    val contentKey: String,

    @field:NotBlank
    @field:Size(max = 40)
    @field:Schema(description = "프롬프트 버전 (바뀌면 모든 본문이 다시 대기열에 오른다)", example = "volunteer-v1")
    val promptVersion: String,

    @field:Size(max = 60)
    @field:Schema(description = "모델", example = "gpt-6-luna")
    val model: String? = null,

    @field:NotBlank
    @field:Size(max = 300)
    @field:Schema(description = "한 줄 요약")
    val summary: String,

    @field:NotBlank
    @field:Size(max = 4000)
    @field:Schema(description = "정리 (마크다운)")
    val details: String,

    @field:Schema(description = "간호사 등 면허가 있어야 지원할 수 있다", nullable = true)
    val licenseRequired: Boolean? = null,

    @field:Schema(description = "학생만 지원할 수 있다", nullable = true)
    val studentOnly: Boolean? = null,

    @field:Schema(description = "간호사·간호 전공을 우대한다", nullable = true)
    val nursePreferred: Boolean? = null,

    @field:Schema(description = "대학생·간호학생도 지원할 수 있다", nullable = true)
    val studentWelcome: Boolean? = null,

    @field:Schema(description = "환자·이용자를 직접 돕는다", nullable = true)
    val patientContact: Boolean? = null,

    @field:Size(max = 500)
    @field:Schema(description = "자격을 판단한 본문 근거", nullable = true)
    val eligibilityEvidence: String? = null,
) {
    fun toEntity() = VolunteerEnrichment(
        contentKey = contentKey,
        promptVersion = promptVersion,
        model = model,
        summary = summary.trim(),
        licenseRequired = licenseRequired,
        studentOnly = studentOnly,
        nursePreferred = nursePreferred,
        studentWelcome = studentWelcome,
        patientContact = patientContact,
        eligibilityEvidence = eligibilityEvidence?.trim(),
        details = details.trim(),
    )
}

@Schema(description = "AI 정리 반영 결과")
data class VolunteerEnrichmentBatchResponse(
    @field:Schema(description = "저장한 건수")
    val saved: Int,

    @field:Schema(description = "지금 공고에 없는 contentKey (본문이 바뀌었다). 저장하지 않았다")
    val unknownContentKeys: List<String>,

    @field:Schema(description = "다시 계산한 카드 수")
    val refreshedPrograms: Int,
)
