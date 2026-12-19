package duit.server.domain.volunteer.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * AI 가 공고 본문을 읽고 만든 요약과 자격 판단 (Surfer 워커가 만들어 보낸다).
 *
 * [contentKey] 는 기관 + 회차 표현을 지운 제목 + 정규화한 본문의 해시라, 같은 내용의 회차·재게시 공고는 한 행을 함께 쓴다.
 * 자격 값이 null 이면 AI 가 본문에서 근거를 찾지 못한 것으로 보고 규칙 분류를 쓴다.
 * [details] 는 표시용 목록(하는 일, 혜택, 준비, 태그) JSON 이다. 서버는 내용을 해석하지 않고 응답에 그대로 싣는다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "volunteer_enrichments",
    uniqueConstraints = [UniqueConstraint(name = "uk_volunteer_enrichments_content", columnNames = ["content_key"])],
)
class VolunteerEnrichment(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @Column(name = "content_key", nullable = false, length = 64, updatable = false)
    val contentKey: String,

    @Column(name = "prompt_version", nullable = false, length = 40)
    var promptVersion: String,

    @Column(length = 60)
    var model: String? = null,

    @Column(nullable = false, length = 300)
    var summary: String,

    @Column(name = "license_required")
    var licenseRequired: Boolean? = null,

    @Column(name = "student_only")
    var studentOnly: Boolean? = null,

    @Column(name = "nurse_preferred")
    var nursePreferred: Boolean? = null,

    @Column(name = "student_welcome")
    var studentWelcome: Boolean? = null,

    @Column(name = "patient_contact")
    var patientContact: Boolean? = null,

    @Column(name = "eligibility_evidence", length = 500)
    var eligibilityEvidence: String? = null,

    @Column(nullable = false, columnDefinition = "TEXT")
    var details: String,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    fun replace(other: VolunteerEnrichment) {
        require(other.contentKey == contentKey) { "다른 본문의 요약입니다" }
        promptVersion = other.promptVersion
        model = other.model
        summary = other.summary
        licenseRequired = other.licenseRequired
        studentOnly = other.studentOnly
        nursePreferred = other.nursePreferred
        studentWelcome = other.studentWelcome
        patientContact = other.patientContact
        eligibilityEvidence = other.eligibilityEvidence
        details = other.details
    }

    /** 규칙 분류에 AI 판단을 덮는다. AI 가 모른다고 한 값(null)은 규칙 값을 둔다. 청소년 전용은 출처 값이라 덮지 않는다 */
    fun overlay(rule: VolunteerTraits): VolunteerTraits = rule.copy(
        licenseRequired = licenseRequired ?: rule.licenseRequired,
        studentOnly = studentOnly ?: rule.studentOnly,
        nursePreferred = nursePreferred ?: rule.nursePreferred,
        studentWelcome = studentWelcome ?: rule.studentWelcome,
        patientContact = patientContact ?: rule.patientContact,
    )
}
