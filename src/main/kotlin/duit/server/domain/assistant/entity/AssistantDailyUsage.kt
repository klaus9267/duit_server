package duit.server.domain.assistant.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.LocalDate

/**
 * 사용자 한 명의 하루 사용량 (한국 날짜). 질문을 받기 전에 조건부 UPDATE 로 한 건을 예약하고, 끝나면 비용을 더한다.
 */
@Entity
@Table(
    name = "assistant_daily_usages",
    uniqueConstraints = [UniqueConstraint(name = "uk_assistant_daily_usages_user_date", columnNames = ["user_id", "usage_date"])],
)
class AssistantDailyUsage(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(name = "usage_date", nullable = false, updatable = false)
    val usageDate: LocalDate,

    @Column(name = "message_count", nullable = false)
    var messageCount: Int = 0,

    /** 답을 주지 못해 [messageCount] 에서 뺀 질문 수 */
    @Column(name = "uncounted_count", nullable = false)
    var uncountedCount: Int = 0,

    /** 비용 (USD × 1,000,000) */
    @Column(name = "cost_micros", nullable = false)
    var costMicros: Long = 0,

    @Column(name = "prompt_tokens", nullable = false)
    var promptTokens: Long = 0,

    @Column(name = "completion_tokens", nullable = false)
    var completionTokens: Long = 0,
)
