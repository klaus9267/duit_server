package duit.server.domain.assistant.dto

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.assistant.entity.AssistantControl
import duit.server.domain.assistant.entity.AssistantDailyBudget
import duit.server.domain.assistant.entity.AssistantFeedback
import duit.server.domain.assistant.entity.AssistantMemory
import duit.server.domain.assistant.entity.AssistantMemoryCategory
import duit.server.domain.assistant.entity.AssistantMemorySource
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.service.AssistantActionResult
import io.swagger.v3.oas.annotations.media.Schema
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime

@Schema(description = "AI 비서 상태 (화면을 열 때 부른다)")
data class AssistantStatusResponse(
    @field:Schema(description = "지금 질문을 받을 수 있는지. false 면 message 를 보여 주고 입력창을 잠근다")
    val available: Boolean,
    @field:Schema(description = "받을 수 없는 까닭 (ASSISTANT_UNAVAILABLE, ASSISTANT_PAUSED)")
    val code: String? = null,
    @field:Schema(description = "사용자에게 보일 말", example = "앗.. 지금은 요청을 처리할 수 없어요. 잠시 후 다시 시도해 주세요.")
    val message: String? = null,
    @field:Schema(description = "다시 열릴 때까지 남은 초 (알 때만)")
    val retryAfterSeconds: Long? = null,
    @field:Schema(description = "비서 이름", example = "듀잇 AI")
    val name: String,
    val quota: AssistantQuotaResponse,
    @field:Schema(description = "질문 최대 글자 수", example = "2000")
    val maxInputChars: Int,
    @field:Schema(description = "기억 기능을 켰는지")
    val memoryEnabled: Boolean,
    @field:Schema(description = "내 근무표를 읽어도 되는지. 처음에는 꺼져 있고, 근무를 처음 물을 때 비서가 묻는다")
    val dutyAccess: Boolean,
    @field:Schema(description = "아직 답하는 중인 차례 (있으면 GET /turns/{turnId}/stream 으로 다시 붙는다)")
    val runningTurnId: Long? = null,
    @field:Schema(description = "입력창 위 추천 질문 (보던 화면에 맞춘다)")
    val suggestions: List<AssistantSuggestion>,
)

data class AssistantQuotaResponse(
    @field:Schema(description = "오늘 보낼 수 있는 질문 수", example = "30")
    val limit: Int,
    val used: Int,
    @field:Schema(description = "남은 질문 수", example = "27")
    val remaining: Int,
    @field:Schema(description = "다시 차는 시각 (한국 시각)")
    val resetsAt: LocalDateTime,
)

data class AssistantSuggestion(
    @field:Schema(description = "칩에 보일 글", example = "비슷한 공고 찾기")
    val label: String,
    @field:Schema(description = "누르면 보낼 질문", example = "이 공고랑 비슷한 조건의 다른 공고도 찾아줘")
    val text: String,
)

@Schema(description = "대화의 한 차례 (질문과 답)")
data class AssistantTurnResponse(
    val turnId: Long,
    val clientMessageId: String,
    @field:Schema(description = "사용자가 보낸 질문")
    val userText: String,
    @field:Schema(description = "질문할 때 보던 화면")
    val screen: String? = null,
    val ref: String? = null,
    @field:Schema(description = "RUNNING / COMPLETED / FAILED / INTERRUPTED / CANCELLED")
    val status: AssistantTurnStatus,
    @field:Schema(description = "답 조각 목록 (text, widget, confirm, notice, suggestions). 형식은 rules/assistant.md")
    val parts: JsonNode,
    val feedback: AssistantFeedback? = null,
    val createdAt: LocalDateTime?,
    val completedAt: LocalDateTime?,
    @field:Schema(description = "위젯 id 별로 사용자가 넣은 값 (퀴즈 답·입력칸). 넣은 것이 없으면 빈 객체")
    val widgetInputs: Map<String, AssistantWidgetInputsState> = emptyMap(),
)

@Schema(description = "사용자가 위젯 하나에 넣은 값")
data class AssistantWidgetInputsState(
    @field:Schema(description = "{\"state\":{이름:값}, \"quizzes\":{노드 경로:{answers, index, finished}}} (rules/assistant.md \"위젯 입력\")")
    val inputs: JsonNode,
    @field:Schema(description = "고칠 때마다 1씩 는다. 기기는 가진 것보다 큰 revision 만 받아들인다")
    val revision: Int,
    val updatedAt: LocalDateTime?,
)

@Schema(description = "위젯 입력을 저장했다")
data class AssistantWidgetInputsResponse(
    val turnId: Long,
    val widgetId: String,
    @field:Schema(description = "저장된 값의 번호 (같은 값을 다시 보내면 그대로)")
    val revision: Int,
    val updatedAt: LocalDateTime?,
)

@Schema(description = "대화 기록 (오래된 것부터). 더 앞선 기록은 before=nextBefore 로 받는다")
data class AssistantHistoryResponse(
    val items: List<AssistantTurnResponse>,
    val hasMore: Boolean,
    val nextBefore: Long?,
)

data class AssistantCancelResponse(
    val turnId: Long,
    @field:Schema(description = "멈춤을 요청했는지 (이미 끝난 차례면 false)")
    val cancelled: Boolean,
)

@Schema(description = "비서가 기억하는 것 (사용자가 보고 고치고 지울 수 있다)")
data class AssistantMemoriesResponse(
    val enabled: Boolean,
    @field:Schema(description = "최대 개수", example = "40")
    val limit: Int,
    val items: List<AssistantMemoryResponse>,
)

data class AssistantMemoryResponse(
    val id: Long,
    val category: AssistantMemoryCategory,
    @field:Schema(description = "분류 이름", example = "선호")
    val categoryLabel: String,
    val content: String,
    @field:Schema(description = "USER(직접 추가·요청) / AGENT(대화 중 비서가 저장) / COMPACTION(대화 정리 중 저장)")
    val source: AssistantMemorySource,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?,
) {
    companion object {
        fun from(memory: AssistantMemory) = AssistantMemoryResponse(
            id = memory.id!!,
            category = memory.category,
            categoryLabel = memory.category.displayName,
            content = memory.content,
            source = memory.source,
            createdAt = memory.createdAt,
            updatedAt = memory.updatedAt,
        )
    }
}

@Schema(description = "버튼 실행 결과")
data class AssistantActionResponse(
    val actionId: String,
    @field:Schema(description = "DONE / FAILED")
    val status: String,
    @field:Schema(description = "사용자에게 보일 말", example = "북마크를 해제했어요")
    val message: String,
    @field:Schema(description = "이미 처리한 버튼을 다시 눌렀다")
    val alreadyHandled: Boolean,
    @field:Schema(description = "true 면 버튼이 있던 차례의 질문을 같은 clientMessageId 로 다시 보낸다. 멈춰 둔 답이 그 자리에서 이어진다")
    val resendQuestion: Boolean = false,
) {
    companion object {
        fun from(result: AssistantActionResult) = AssistantActionResponse(
            actionId = result.actionId,
            status = result.status.name,
            message = result.message,
            alreadyHandled = result.alreadyHandled,
            resendQuestion = result.resendQuestion,
        )
    }
}

@Schema(description = "AI 비서 운영 현황 (관리자)")
data class AssistantAdminUsageResponse(
    val control: AssistantControlResponse,
    val days: List<AssistantDailyBudgetResponse>,
    @field:Schema(description = "기간 합계 비용 (USD)")
    val totalCostUsd: BigDecimal,
)

data class AssistantControlResponse(
    val paused: Boolean,
    val pauseMessage: String?,
    val providerBlockedUntil: LocalDateTime?,
    val providerBlockReason: String?,
    val updatedBy: String?,
    val updatedAt: LocalDateTime?,
) {
    companion object {
        fun from(control: AssistantControl?) = AssistantControlResponse(
            paused = control?.paused ?: false,
            pauseMessage = control?.pauseMessage,
            providerBlockedUntil = control?.providerBlockedUntil,
            providerBlockReason = control?.providerBlockReason,
            updatedBy = control?.updatedBy,
            updatedAt = control?.updatedAt,
        )
    }
}

data class AssistantDailyBudgetResponse(
    val date: LocalDate,
    val messages: Int,
    val modelCalls: Int,
    val costUsd: BigDecimal,
    @field:Schema(description = "costUsd 가운데 듀잇 플러스가 쓴 비용. 서비스 전체 상한에는 세지 않는다")
    val plusCostUsd: BigDecimal,
    val promptTokens: Long,
    val cachedTokens: Long,
    val completionTokens: Long,
) {
    companion object {
        fun from(budget: AssistantDailyBudget) = AssistantDailyBudgetResponse(
            date = budget.usageDate,
            messages = budget.messageCount,
            modelCalls = budget.modelCalls,
            costUsd = usd(budget.costMicros),
            plusCostUsd = usd(budget.plusCostMicros),
            promptTokens = budget.promptTokens,
            cachedTokens = budget.cachedTokens,
            completionTokens = budget.completionTokens,
        )

        fun usd(micros: Long): BigDecimal = BigDecimal.valueOf(micros).divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP)
    }
}
