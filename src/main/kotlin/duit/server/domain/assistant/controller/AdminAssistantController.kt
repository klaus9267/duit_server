package duit.server.domain.assistant.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.assistant.dto.AssistantAdminUsageResponse
import duit.server.domain.assistant.dto.AssistantControlRequest
import duit.server.domain.assistant.dto.AssistantControlResponse
import duit.server.domain.assistant.dto.AssistantDailyBudgetResponse
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.AssistantUsageService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("api/v1/admin/assistant")
@Tag(name = "Admin Assistant", description = "AI 비서 운영 (비용 현황·긴급 정지)")
class AdminAssistantController(
    private val usageService: AssistantUsageService,
    private val clock: AssistantClock,
) {
    @GetMapping("usage")
    @Operation(summary = "AI 비서 비용 현황", description = "날짜별 질문 수·모델 호출·토큰·비용과 지금 스위치 상태. 기본은 최근 30일")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun usage(
        @Parameter(description = "시작일 (한국 날짜)") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) from: LocalDate?,
        @Parameter(description = "종료일 (한국 날짜)") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) to: LocalDate?,
    ): AssistantAdminUsageResponse {
        val end = to ?: clock.today()
        val days = usageService.budgets(from ?: end.minusDays(DEFAULT_DAYS), end)
        return AssistantAdminUsageResponse(
            control = AssistantControlResponse.from(usageService.control()),
            days = days.map(AssistantDailyBudgetResponse::from),
            totalCostUsd = AssistantDailyBudgetResponse.usd(days.sumOf { it.costMicros }),
        )
    }

    @PutMapping("control")
    @Operation(
        summary = "AI 비서 멈추기·다시 열기",
        description = "paused=true 면 모든 사용자에게 안내 문구를 보이고 질문을 받지 않는다 (서버 여러 대에 몇 초 안에 적용). clearProviderBlock 으로 공급자 거절에 의한 잠시 닫힘도 푼다"
    )
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun control(@Valid @RequestBody request: AssistantControlRequest): AssistantControlResponse {
        val actor = SecurityContextHolder.getContext().authentication?.principal?.let { principal ->
            if (principal is Long) "admin:$principal" else "api-key"
        } ?: "unknown"
        return AssistantControlResponse.from(
            usageService.updateControl(request.paused!!, request.pauseMessage, request.clearProviderBlock, actor)
        )
    }

    companion object {
        private const val DEFAULT_DAYS = 29L
    }
}
