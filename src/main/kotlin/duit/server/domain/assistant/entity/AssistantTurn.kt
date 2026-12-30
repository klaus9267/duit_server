package duit.server.domain.assistant.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 대화의 한 차례: 사용자 질문 하나와 그에 대한 비서의 응답 전부(모델 호출·도구 호출·위젯).
 *
 * - [messagesJson]: 다음 프롬프트에 다시 넣을 모델 형식 메시지 (assistant·tool). 생각(reasoning_content)도 담지만 클라이언트에는 보내지 않는다.
 * - [partsJson]: 화면에 그릴 조각 (글·위젯·안내). 기록 API 는 이것만 준다.
 * - 압축은 차례 단위로 접으므로 도구 호출과 그 결과가 갈라지지 않는다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "assistant_turns",
    uniqueConstraints = [UniqueConstraint(name = "uk_assistant_turns_user_client_message", columnNames = ["user_id", "client_message_id"])],
    indexes = [
        Index(name = "idx_assistant_turns_user_id", columnList = "user_id, id"),
        Index(name = "idx_assistant_turns_status_created", columnList = "status, created_at"),
    ],
)
class AssistantTurn(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    /** 클라이언트가 만든 메시지 ID. 같은 질문을 다시 보내면(네트워크 재시도) 새 차례를 만들지 않는다 */
    @Column(name = "client_message_id", nullable = false, length = 64, updatable = false)
    val clientMessageId: String,

    @Column(name = "user_text", nullable = false, columnDefinition = "TEXT", updatable = false)
    val userText: String,

    /** 질문할 때 보던 화면 (JSON) */
    @Column(name = "context_json", columnDefinition = "TEXT", updatable = false)
    val contextJson: String? = null,

    /** 질문 앞에 붙인 [위젯 입력]: 그 전에 사용자가 위젯에 넣은 값. 지난 차례를 다시 만들 때 똑같이 쓴다 */
    @Column(name = "widget_note", columnDefinition = "TEXT")
    var widgetNote: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: AssistantTurnStatus = AssistantTurnStatus.RUNNING,

    @Column(name = "messages_json", columnDefinition = "MEDIUMTEXT")
    var messagesJson: String? = null,

    @Column(name = "parts_json", columnDefinition = "MEDIUMTEXT")
    var partsJson: String? = null,

    /**
     * 근무표를 보고 답했다. 답은 화면([partsJson])에만 남긴다. [messagesJson] 에는 근무표를 보기 전까지만 담고, 요약과 대화 검색에서도 뺀다.
     * 그래야 읽기를 껐을 때 근무표에서 나온 말이 지난 대화로 남아 있지 않다
     */
    @Column(name = "reads_duties", nullable = false)
    var readsDuties: Boolean = false,

    /** 이 차례(질문 + 응답 메시지)가 프롬프트에서 차지하는 토큰 추정치 */
    @Column(name = "token_estimate", nullable = false)
    var tokenEstimate: Int = 0,

    @Column(name = "model_calls", nullable = false)
    var modelCalls: Int = 0,

    @Column(name = "prompt_tokens", nullable = false)
    var promptTokens: Long = 0,

    @Column(name = "cached_tokens", nullable = false)
    var cachedTokens: Long = 0,

    @Column(name = "completion_tokens", nullable = false)
    var completionTokens: Long = 0,

    /** 비용 (USD × 1,000,000) */
    @Column(name = "cost_micros", nullable = false)
    var costMicros: Long = 0,

    @Column(name = "error_code", length = 40)
    var errorCode: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    var feedback: AssistantFeedback? = null,

    @Column(name = "feedback_reason", length = 300)
    var feedbackReason: String? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime? = null,

    @Column(name = "completed_at")
    var completedAt: LocalDateTime? = null,
) {
    /** 사용자에게 먼저 물어 둔 것이 있어 답을 멈췄다. 사용자가 좋다고 하면 같은 질문에 이어서 답한다 */
    val isWaiting: Boolean get() = status == AssistantTurnStatus.COMPLETED && errorCode == WAITING

    fun finish(
        status: AssistantTurnStatus,
        messagesJson: String?,
        partsJson: String?,
        tokenEstimate: Int,
        usage: TurnUsage,
        errorCode: String? = null,
        now: LocalDateTime = LocalDateTime.now(),
        readsDuties: Boolean = false,
    ) {
        require(status.isFinished) { "끝난 상태로만 마친다: $status" }
        this.status = status
        this.messagesJson = messagesJson
        this.partsJson = partsJson
        this.tokenEstimate = tokenEstimate
        // 멈췄다가 다시 답한 차례는 두 번에 걸쳐 쓴다
        this.modelCalls += usage.modelCalls
        this.promptTokens += usage.promptTokens
        this.cachedTokens += usage.cachedTokens
        this.completionTokens += usage.completionTokens
        this.costMicros += usage.costMicros
        this.errorCode = errorCode
        this.completedAt = now
        this.readsDuties = readsDuties
    }

    /** 멈춰 둔 질문에 처음부터 다시 답한다. [widgetNote] 는 지금까지 위젯에 넣은 값으로 바꾼다 */
    fun reopen(widgetNote: String?) {
        check(isWaiting) { "멈춰 둔 질문이 아닙니다" }
        this.widgetNote = widgetNote
        status = AssistantTurnStatus.RUNNING
        readsDuties = false
        messagesJson = null
        partsJson = null
        tokenEstimate = 0
        errorCode = null
        completedAt = null
    }

    /** 멈춰 둔 질문을 이 답으로 끝낸다 */
    fun settle(messagesJson: String, partsJson: String) {
        check(isWaiting) { "멈춰 둔 질문이 아닙니다" }
        this.messagesJson = messagesJson
        this.partsJson = partsJson
        errorCode = null
    }

    fun rate(feedback: AssistantFeedback?, reason: String?) {
        this.feedback = feedback
        this.feedbackReason = reason?.trim()?.take(300)?.takeIf(String::isNotEmpty)?.takeIf { feedback != null }
    }

    companion object {
        /** [errorCode] 에 적는 까닭: 사용자의 대답을 기다린다 */
        const val WAITING = "WAITING"
    }
}

/** 한 차례(또는 모델 호출 한 번)의 사용량 */
data class TurnUsage(
    val modelCalls: Int = 0,
    val promptTokens: Long = 0,
    val cachedTokens: Long = 0,
    val completionTokens: Long = 0,
    val costMicros: Long = 0,
) {
    operator fun plus(other: TurnUsage) = TurnUsage(
        modelCalls = modelCalls + other.modelCalls,
        promptTokens = promptTokens + other.promptTokens,
        cachedTokens = cachedTokens + other.cachedTokens,
        completionTokens = completionTokens + other.completionTokens,
        costMicros = costMicros + other.costMicros,
    )

    companion object {
        val ZERO = TurnUsage()
    }
}
