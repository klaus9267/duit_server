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
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 비서가 사용자에 대해 기억하는 사실 한 줄 (예: "간호학과 4학년, 내년 2월 국시 응시 예정").
 *
 * 매 차례 프롬프트에 전부 들어가므로 짧게, 사용자당 개수를 제한한다. 사용자는 목록을 보고 지울 수 있다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "assistant_memories",
    indexes = [Index(name = "idx_assistant_memories_user", columnList = "user_id, id")],
)
class AssistantMemory(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var category: AssistantMemoryCategory,

    @Column(nullable = false, length = MAX_CONTENT_LENGTH)
    var content: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var source: AssistantMemorySource,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime? = null,

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime? = null,
) {
    fun revise(category: AssistantMemoryCategory, content: String, source: AssistantMemorySource) {
        this.category = category
        this.content = content
        this.source = source
    }

    companion object {
        const val MAX_CONTENT_LENGTH = 300
    }
}

enum class AssistantMemoryCategory(val displayName: String) {
    /** 신분·경력 (간호학생 3학년, 신규 간호사 1년차) */
    PROFILE("나에 대해"),

    /** 선호 (서울·경기, 3교대 싫음, 정신건강 분야 관심) */
    PREFERENCE("선호"),

    /** 목표 (대학병원 취업, 국시 합격) */
    GOAL("목표"),

    /** 진행 중인 일 (OO병원 서류 제출, 다음 주 면접) */
    SITUATION("진행 중인 일"),

    /** 답하는 방식에 대한 요청 (짧게, 표로) */
    INSTRUCTION("답변 방식"),
}

enum class AssistantMemorySource {
    /** 사용자가 기억해 달라고 했다 */
    USER,

    /** 비서가 대화에서 알아냈다 */
    AGENT,

    /** 대화를 압축하며 남겼다 */
    COMPACTION,
}
