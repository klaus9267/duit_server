package duit.server.domain.volunteer.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.volunteer.dto.admin.VolunteerAdminProgramResponse
import duit.server.domain.volunteer.dto.admin.VolunteerCategoryRequest
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentBatchRequest
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentBatchResponse
import duit.server.domain.volunteer.dto.admin.VolunteerEnrichmentTask
import duit.server.domain.volunteer.dto.admin.VolunteerHiddenRequest
import duit.server.domain.volunteer.dto.admin.VolunteerMergeRequest
import duit.server.domain.volunteer.dto.admin.VolunteerSyncStatusResponse
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import duit.server.domain.volunteer.service.VolunteerAdminService
import duit.server.domain.volunteer.service.VolunteerEnrichmentService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/admin/volunteers")
@Tag(name = "Volunteer Admin", description = "봉사 피드 운영 — 수집 상태, 카드 고치기, AI 정리 (관리자·운영 도구 API 키)")
class VolunteerAdminController(
    private val adminService: VolunteerAdminService,
    private val enrichmentService: VolunteerEnrichmentService,
) {
    @GetMapping("sync-status")
    @RequireAdmin(allowApiKey = true)
    @Operation(summary = "수집 상태", description = "작업별 마지막 실행·오류, 오늘 외부 API 사용량, 출처별 공고 수, 상세 대기 수")
    @ResponseStatus(HttpStatus.OK)
    fun syncStatus(): VolunteerSyncStatusResponse = adminService.syncStatus()

    @PostMapping("sync/{task}")
    @RequireAdmin(allowApiKey = true)
    @Operation(
        summary = "수집 작업 바로 실행",
        description = "뒤에서 돈다 (202). 다른 수집이 돌고 있으면 건너뛴다 — sync-status 로 확인. 외부 API 일일 예산을 쓰므로 필요할 때만.",
    )
    @ResponseStatus(HttpStatus.ACCEPTED)
    fun runNow(@PathVariable task: VolunteerSyncTask) = adminService.runNow(task)

    @PatchMapping("programs/{programId}/hidden")
    @RequireAdmin(allowApiKey = true)
    @Operation(summary = "카드 숨김", description = "숨긴 카드는 피드·상세·알림에서 빠진다. 수집이 다시 보이게 하지 않는다.")
    @ResponseStatus(HttpStatus.OK)
    fun hide(@PathVariable programId: Long, @Valid @RequestBody request: VolunteerHiddenRequest): VolunteerAdminProgramResponse =
        adminService.hide(programId, request.hidden!!)

    @PatchMapping("programs/{programId}/category")
    @RequireAdmin(allowApiKey = true)
    @Operation(summary = "카드 분류 고정", description = "규칙 분류가 틀린 카드의 분류를 고정한다. category=null 이면 고정을 푼다.")
    @ResponseStatus(HttpStatus.OK)
    fun overrideCategory(@PathVariable programId: Long, @RequestBody request: VolunteerCategoryRequest): VolunteerAdminProgramResponse =
        adminService.overrideCategory(programId, request.category)

    @PostMapping("programs/{programId}/merge")
    @RequireAdmin(allowApiKey = true)
    @Operation(
        summary = "카드 합치기",
        description = "중복을 못 찾은 두 카드를 합친다. 경로의 카드의 공고·DU-IT 행사·북마크를 targetProgramId 카드로 옮기고 경로의 카드를 지운다 (그 카드의 알람도 지워진다). 두 카드 모두 DU-IT 행사가 있으면 409.",
    )
    @ResponseStatus(HttpStatus.OK)
    fun merge(@PathVariable programId: Long, @Valid @RequestBody request: VolunteerMergeRequest): VolunteerAdminProgramResponse =
        adminService.merge(programId, request.targetProgramId!!)

    @PostMapping("postings/{postingId}/detach")
    @RequireAdmin(allowApiKey = true)
    @Operation(summary = "공고 떼어 내기", description = "잘못 묶인 공고 한 건을 새 카드로 옮긴다. 카드에 공고가 하나뿐이면 409.")
    @ResponseStatus(HttpStatus.OK)
    fun detachPosting(@PathVariable postingId: Long): VolunteerAdminProgramResponse = adminService.detachPosting(postingId)

    @GetMapping("matches")
    @RequireAdmin(allowApiKey = true)
    @Operation(
        summary = "피드에 이미 있는 봉사 찾기 (서퍼)",
        description = "봉사 행사를 올리기 전에 같은 봉사가 1365·VMS 로 피드에 있는지 본다. url(1365·VMS 공고 링크) 또는 title(+hostName). 있어도 행사를 올려도 된다 — 다음 수집이 같은 카드에 묶는다.",
    )
    @ResponseStatus(HttpStatus.OK)
    fun findMatches(
        @RequestParam(required = false) url: String?,
        @RequestParam(required = false) title: String?,
        @RequestParam(required = false) hostName: String?,
    ): List<VolunteerAdminProgramResponse> = adminService.findMatches(url, title, hostName)

    @GetMapping("enrichments/pending")
    @RequireAdmin(allowApiKey = true)
    @Operation(
        summary = "AI 정리 대기 본문 (서퍼 워커)",
        description = "promptVersion 의 정리가 없는 본문. 같은 본문(contentKey)은 한 번만 준다. 최근 공고부터.",
    )
    @ResponseStatus(HttpStatus.OK)
    fun pendingEnrichments(
        @Parameter(description = "프롬프트 버전", example = "volunteer-v1")
        @RequestParam promptVersion: String,
        @Parameter(description = "개수 (1~100)", example = "50")
        @RequestParam(defaultValue = "50") limit: Int,
    ): List<VolunteerEnrichmentTask> = enrichmentService.pending(promptVersion, limit)

    @PutMapping("enrichments")
    @RequireAdmin(allowApiKey = true)
    @Operation(
        summary = "AI 정리 결과 넣기 (서퍼 워커)",
        description = "contentKey 마다 넣거나 바꾼다. 지금 공고에 없는 contentKey 는 저장하지 않고 돌려준다. 그 본문을 쓰는 카드의 요약·자격 칩을 다시 계산한다.",
    )
    @ResponseStatus(HttpStatus.OK)
    fun saveEnrichments(@Valid @RequestBody request: VolunteerEnrichmentBatchRequest): VolunteerEnrichmentBatchResponse =
        enrichmentService.save(request)
}
