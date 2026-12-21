package duit.server.domain.assistant.entity

import duit.server.domain.assistant.ui.ServerActionType
import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 위젯 버튼이 서버에서 할 일 (북마크 추가·해제, 알림 구독·해지).
 *
 * 모델은 버튼에 할 일을 적을 뿐 직접 하지 않는다: 서버가 이 행을 만들고 버튼에는 추측할 수 없는 [id] 만 넣는다.
 * 사용자가 누르면 그 사용자의 행일 때만 한 번 실행한다. 그래서 대화에 섞인 지시(프롬프트 인젝션)가 사용자 몰래 바꾸는 일이 없다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "assistant_actions",
    indexes = [
        Index(name = "idx_assistant_actions_user_created", columnList = "user_id, created_at"),
        Index(name = "idx_assistant_actions_expires", columnList = "expires_at"),
    ],
)
class AssistantAction(
    @Id
    @Column(length = 32)
    val id: String,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Column(name = "turn_id", updatable = false)
    val turnId: Long? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    val type: ServerActionType,

    /** 대상 ("job:123"). 대상이 없는 할 일(키워드 구독)은 null */
    @Column(length = 40, updatable = false)
    val target: String? = null,

    @Column(name = "params_json", length = 1000, updatable = false)
    val paramsJson: String? = null,

    @Column(nullable = false, length = 60, updatable = false)
    val label: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: AssistantActionStatus = AssistantActionStatus.PENDING,

    @Column(name = "result_message", length = 200)
    var resultMessage: String? = null,

    @Column(name = "expires_at", nullable = false, updatable = false)
    val expiresAt: LocalDateTime,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime? = null,

    @Column(name = "completed_at")
    var completedAt: LocalDateTime? = null,
) {
    fun isExpired(now: LocalDateTime) = !expiresAt.isAfter(now)

    fun complete(status: AssistantActionStatus, message: String?, now: LocalDateTime = LocalDateTime.now()) {
        require(status != AssistantActionStatus.PENDING) { "끝난 상태로만 바꾼다" }
        this.status = status
        this.resultMessage = message?.take(200)
        this.completedAt = now
    }
}

enum class AssistantActionStatus {
    PENDING,
    DONE,
    FAILED,
}
