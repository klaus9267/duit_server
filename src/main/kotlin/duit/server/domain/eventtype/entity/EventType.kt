package duit.server.domain.eventtype.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.Id
import jakarta.persistence.PostLoad
import jakarta.persistence.PostPersist
import jakarta.persistence.Table
import jakarta.persistence.Transient
import jakarta.persistence.UniqueConstraint
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.domain.Persistable
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 행사 유형. 관리자와 운영 도구(API 키)가 추가·수정·삭제한다 (2026-12-20 전에는 enum 으로 코드에 박혀 있었다).
 *
 * - [code]: 행사·구독이 가리키는 키. 만든 뒤에는 바꾸지 않는다 (`events.event_type`·`subscriptions.event_type` 외래키)
 * - [name]: 한국어 이름. 앱·웹·서퍼가 `GET /api/v1/event-types` 로 받아 보여 준다
 * - [description]: 어떤 행사가 이 유형인지. 웹의 유형 소개와 서퍼의 유형 판단에 쓰인다
 * - [legacyCode]: 유형 목록이 앱에 박혀 있는 옛 앱에 이 유형 대신 보낼 기본 유형 ([LegacyEventType]). 기본 유형은 자기 자신이다
 *
 * 코드를 직접 정하므로 [Persistable] 로 새 엔티티임을 알린다. 그러지 않으면 `save` 가 merge 로 같은 코드의 유형을 덮어쓴다
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "event_types",
    uniqueConstraints = [UniqueConstraint(name = "uk_event_types_name", columnNames = ["name"])],
)
class EventType(
    @Id
    @Column(length = CODE_LENGTH)
    val code: String,

    @Column(nullable = false, length = NAME_LENGTH)
    var name: String,

    @Column(nullable = false, length = DESCRIPTION_LENGTH)
    var description: String,

    @Column(name = "display_order", nullable = false)
    var displayOrder: Int,

    legacyCode: String = defaultLegacyCode(code),

    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) : Persistable<String> {

    @Column(name = "legacy_code", nullable = false, length = CODE_LENGTH)
    var legacyCode: String = requireLegacyCode(code, legacyCode)
        protected set

    @Transient
    private var isNewEntity: Boolean = true

    /** 기본 유형(옛 앱이 아는 11개)인지. 기본 유형은 옛 앱에서도 그대로 보이므로 대체 유형이 자기 자신으로 고정이다 */
    val isBuiltIn: Boolean
        get() = LegacyEventType.contains(code)

    fun changeLegacyCode(newLegacyCode: String) {
        legacyCode = requireLegacyCode(code, newLegacyCode)
    }

    override fun getId(): String = code

    override fun isNew(): Boolean = isNewEntity

    @PostLoad
    @PostPersist
    fun markPersisted() {
        isNewEntity = false
    }

    companion object {
        const val CODE_LENGTH = 30
        const val NAME_LENGTH = 30
        const val DESCRIPTION_LENGTH = 300

        /** 영문 대문자로 시작하는 대문자·숫자·밑줄 2~30자 (옛 enum 이름과 같은 꼴) */
        const val CODE_PATTERN = "^[A-Z][A-Z0-9_]{1,29}$"

        /** 다른 유형에 맞지 않는 행사. 새 유형의 기본 대체 유형이라 지울 수 없다 */
        const val ETC = "ETC"

        /** 봉사 피드가 DU-IT 행사를 모으는 유형 */
        const val VOLUNTEER = "VOLUNTEER"

        /** 대체 유형을 정하지 않았을 때: 기본 유형이면 자기 자신, 새 유형이면 기타 */
        fun defaultLegacyCode(code: String): String = if (LegacyEventType.contains(code)) code else ETC

        /** 대체 유형이 될 수 있는 값인지 (기본 유형 중 하나, 기본 유형이면 자기 자신). 아니면 400 */
        fun requireLegacyCode(code: String, legacyCode: String): String {
            require(LegacyEventType.contains(legacyCode)) { "옛 앱에서 보일 유형은 기본 유형 중 하나여야 합니다: $legacyCode" }
            require(!LegacyEventType.contains(code) || legacyCode == code) {
                "기본 유형은 옛 앱에서도 그대로 보여서 다른 유형으로 바꿀 수 없습니다: $code"
            }
            return legacyCode
        }
    }
}
