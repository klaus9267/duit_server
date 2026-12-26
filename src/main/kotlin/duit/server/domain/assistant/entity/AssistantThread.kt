package duit.server.domain.assistant.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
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
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 사용자 한 명의 AI 비서 대화. 사용자당 하나이고 새 대화를 여는 기능은 없다.
 *
 * 오래된 차례는 [summary] 로 접히고([summaryThroughTurnId] 까지), 그 뒤 차례만 원문으로 프롬프트에 들어간다.
 * [activeRunToken] 은 한 사용자가 두 차례를 동시에 돌리지 못하게 잡는 잠금이다 (조건부 UPDATE 라 서버 여러 대에서도 안전).
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "assistant_threads",
    uniqueConstraints = [UniqueConstraint(name = "uk_assistant_threads_user", columnNames = ["user_id"])],
)
class AssistantThread(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(columnDefinition = "TEXT")
    var summary: String? = null,

    @Column(name = "summary_through_turn_id")
    var summaryThroughTurnId: Long? = null,

    @Column(name = "summary_tokens", nullable = false)
    var summaryTokens: Int = 0,

    @Column(name = "compaction_count", nullable = false)
    var compactionCount: Int = 0,

    /** 끄면 기억을 프롬프트에 넣지 않고 새로 저장하지도 않는다 */
    @Column(name = "memory_enabled", nullable = false)
    var memoryEnabled: Boolean = true,

    /** 근무표를 읽어도 된다고 했다. 처음 근무를 물을 때 비서가 묻는다 */
    @Column(name = "duty_access", nullable = false)
    var dutyAccess: Boolean = false,

    @Column(name = "active_run_token", length = 36)
    var activeRunToken: String? = null,

    @Column(name = "active_run_started_at")
    var activeRunStartedAt: LocalDateTime? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime? = null,

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime? = null,
) {
    /** 요약은 앞으로만 접힌다: 이미 접은 차례를 다시 펴지 않는다 */
    fun foldInto(newSummary: String, summaryTokens: Int, throughTurnId: Long) {
        require(throughTurnId > (summaryThroughTurnId ?: 0)) { "이미 접은 차례까지만 다시 접을 수 없다" }
        this.summary = newSummary
        this.summaryTokens = summaryTokens
        this.summaryThroughTurnId = throughTurnId
        this.compactionCount += 1
    }
}
