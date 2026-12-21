package duit.server.domain.assistant.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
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
 * 사용자가 답 위젯 하나에 넣은 값 (퀴즈에서 고른 답, 계산기·선택지·체크리스트·입력칸의 값).
 *
 * - 앱이 입력이 멈출 때마다 통째로 보내고, 서버는 [revision] 을 1씩 올려 다른 기기에 알린다. 기기는 더 큰 revision 만 받아들인다.
 * - [reportedRevision] 은 비서에게 알린 revision. 다음 질문 앞에 그 뒤로 바뀐 위젯만 [위젯 입력]으로 붙인다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "assistant_widget_inputs",
    uniqueConstraints = [UniqueConstraint(name = "uk_assistant_widget_inputs_turn_widget", columnNames = ["turn_id", "widget_id"])],
    indexes = [Index(name = "idx_assistant_widget_inputs_user_updated", columnList = "user_id, updated_at")],
)
class AssistantWidgetInput(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "turn_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val turn: AssistantTurn,

    /** 위젯 문서의 id (w_…) */
    @Column(name = "widget_id", nullable = false, length = 40, updatable = false)
    val widgetId: String,

    /** `{"state":{…}, "quizzes":{…}}` (WidgetInputs 가 다듬은 모양) */
    @Column(name = "inputs_json", nullable = false, columnDefinition = "TEXT")
    var inputsJson: String,

    @Column(nullable = false)
    var revision: Int = 1,

    @Column(name = "reported_revision", nullable = false)
    var reportedRevision: Int = 0,

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: LocalDateTime? = null,

    @Column(name = "updated_at", nullable = false)
    var updatedAt: LocalDateTime,
) {
    /** 새 값으로 바꾼다. 같은 값이면 revision 을 올리지 않는다 (다른 기기에 알릴 것이 없다) */
    fun replace(inputsJson: String, now: LocalDateTime): Boolean {
        if (this.inputsJson == inputsJson) return false
        this.inputsJson = inputsJson
        this.revision += 1
        this.updatedAt = now
        return true
    }

    companion object {
        const val MAX_WIDGET_ID_LENGTH = 40
    }
}
