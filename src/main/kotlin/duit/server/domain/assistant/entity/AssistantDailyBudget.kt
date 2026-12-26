package duit.server.domain.assistant.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.LocalDate

/**
 * 서비스 전체의 하루 비용 (한국 날짜). 하루·한 달 상한을 넘으면 질문을 받지 않는다.
 * 압축처럼 사용자 질문이 아닌 호출의 비용도 여기에 더한다.
 */
@Entity
@Table(name = "assistant_daily_budgets")
class AssistantDailyBudget(
    @Id
    @Column(name = "usage_date")
    val usageDate: LocalDate,

    @Column(name = "message_count", nullable = false)
    var messageCount: Int = 0,

    @Column(name = "model_calls", nullable = false)
    var modelCalls: Int = 0,

    /** 비용 (USD × 1,000,000) */
    @Column(name = "cost_micros", nullable = false)
    var costMicros: Long = 0,

    /** [costMicros] 가운데 듀잇 플러스가 쓴 비용. 서비스 전체 상한에는 세지 않는다 */
    @Column(name = "plus_cost_micros", nullable = false)
    var plusCostMicros: Long = 0,

    @Column(name = "prompt_tokens", nullable = false)
    var promptTokens: Long = 0,

    @Column(name = "cached_tokens", nullable = false)
    var cachedTokens: Long = 0,

    @Column(name = "completion_tokens", nullable = false)
    var completionTokens: Long = 0,
)
