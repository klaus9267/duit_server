package duit.server.domain.subscription.entity

import duit.server.domain.host.entity.Host
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.entity.VolunteerOrganization
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDateTime

/**
 * 구독 엔티티 — [SubscriptionType] 의 폴리모픽 row.
 *
 * type 별로 채워지는 대상 컬럼이 하나씩 다름:
 *  - [SubscriptionType.EVENT_KEYWORD] / [SubscriptionType.JOB_KEYWORD] / [SubscriptionType.VOLUNTEER_KEYWORD] → [keyword]
 *  - [SubscriptionType.EVENT_HOST]   → [host]
 *  - [SubscriptionType.EVENT_TYPE]   → [eventType]
 *  - [SubscriptionType.JOB_COMPANY]  → [company]
 *  - [SubscriptionType.VOLUNTEER_ORGANIZATION] → [volunteerOrganization]
 *  - [SubscriptionType.VOLUNTEER_REGION] → [region] (+ 선택 [sigungu])
 *
 * 봉사 구독은 [eligibility] 도 채운다: 고른 자격(간호학생·간호사)으로 지원할 수 없는 봉사는 알리지 않는다.
 *
 * invariant 는 [init] 블록에서 강제. 잘못된 조합으로 생성하면 [IllegalArgumentException].
 *
 * 동일 사용자의 같은 (type + 대상) 중복 구독 방지는 SubscriptionFactory 의 명시 체크로 처리
 * (MySQL UNIQUE 가 nullable 컬럼에서 NULL distinct 라 DB 단 보장 어려움).
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(name = "subscriptions")
class Subscription(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    val user: User,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    val type: SubscriptionType,

    @Column(length = 50)
    val keyword: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "host_id")
    val host: Host? = null,

    // 행사 유형 코드 (event_types.code 외래키). 유형을 지우면 그 유형의 구독도 함께 지운다 (EventTypeService.delete)
    @Column(name = "event_type", length = 30)
    val eventType: String? = null,

    /**
     * 옛 앱 방식의 유형 구독인지 ([SubscriptionType.EVENT_TYPE] 에서만 뜻이 있다).
     * 옛 앱에는 관리자가 추가한 유형의 행사가 대체 유형으로 보이므로, 이 구독은 대체 유형이 이 유형인 새 유형의 행사에도 울린다
     * (옛 앱으로 연수를 구독한 사람은 연수로 보이는 인턴십 행사도 알림을 받는다).
     * 새 클라이언트가 eventTypeCode 로 만든 구독은 false 로, 그 유형의 행사에만 울린다.
     * 이 컬럼 전의 구독과 이전 서버가 만든 구독은 모두 옛 앱의 것이라 DB 기본값이 true 다 (V20)
     */
    @Column(name = "legacy_match", nullable = false)
    val legacyMatch: Boolean = true,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    val company: Company? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "volunteer_organization_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val volunteerOrganization: VolunteerOrganization? = null,

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    val region: WorkRegion? = null,

    @Column(length = 40)
    val sigungu: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    val eligibility: VolunteerEligibility? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    val createdAt: LocalDateTime = LocalDateTime.now(),
) {
    init {
        val (required, particle) = when (type) {
            SubscriptionType.EVENT_KEYWORD, SubscriptionType.JOB_KEYWORD, SubscriptionType.VOLUNTEER_KEYWORD -> "keyword" to "가"
            SubscriptionType.EVENT_HOST -> "host" to "가"
            SubscriptionType.EVENT_TYPE -> "eventType" to "이"
            SubscriptionType.JOB_COMPANY -> "company" to "가"
            SubscriptionType.VOLUNTEER_ORGANIZATION -> "volunteerOrganization" to "이"
            SubscriptionType.VOLUNTEER_REGION -> "region" to "이"
        }
        val filled = listOfNotNull(
            "keyword".takeUnless { keyword.isNullOrBlank() },
            "host".takeIf { host != null },
            "eventType".takeIf { eventType != null },
            "company".takeIf { company != null },
            "volunteerOrganization".takeIf { volunteerOrganization != null },
            "region".takeIf { region != null },
        )
        require(required in filled) { "$type 구독에는 $required $particle 필요합니다" }
        require(filled.size == 1) { "$type 구독에는 $required 외 다른 대상 필드가 채워지면 안 됩니다" }
        require(sigungu == null || type == SubscriptionType.VOLUNTEER_REGION) { "$type 구독에는 sigungu 를 채울 수 없습니다" }
        require((eligibility != null) == type.isVolunteer) {
            if (type.isVolunteer) "$type 구독에는 eligibility 가 필요합니다" else "$type 구독에는 eligibility 를 채울 수 없습니다"
        }
    }
}
