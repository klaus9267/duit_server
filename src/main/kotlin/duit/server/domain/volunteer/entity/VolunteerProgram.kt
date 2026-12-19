package duit.server.domain.volunteer.entity

import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.WorkRegion
import jakarta.persistence.Column
import jakarta.persistence.Embedded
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
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 봉사 피드 카드. 같은 봉사의 회차(시리즈)와 출처 간 중복 공고([VolunteerPosting])를 한 카드로 묶는다.
 * DU-IT 행사([event])가 있으면 그 행사가 대표다.
 *
 * 피드의 정렬·필터 값은 묶인 공고와 행사로부터 계산해 둔다 ([refresh]). 카드를 읽을 때는 이 행만 읽는다.
 * 공고가 한 번 카드에 묶이면 수집이 다시 묶지 않는다 — 북마크·알림이 가리키는 카드가 바뀌지 않는다. 묶음을 고칠 때는 관리자 API 를 쓴다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "volunteer_programs",
    indexes = [
        Index(name = "idx_volunteer_programs_deadline", columnList = "listed, recruit_end_date, id"),
        Index(name = "idx_volunteer_programs_region_deadline", columnList = "listed, region, recruit_end_date, id"),
        Index(name = "idx_volunteer_programs_latest", columnList = "listed, last_posted_at, id"),
        Index(name = "idx_volunteer_programs_organization", columnList = "organization_id, recruit_end_date"),
        Index(name = "idx_volunteer_programs_status_deadline", columnList = "status, recruit_end_date"),
        Index(name = "idx_volunteer_programs_alert", columnList = "alerted_at"),
    ],
)
class VolunteerProgram(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false)
    var organization: VolunteerOrganization,

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", unique = true)
    @OnDelete(action = OnDeleteAction.SET_NULL)
    var event: Event? = null,

    /** [event] 의 id. 피드가 행사를 읽지 않고 행사 id 를 주려고 같은 열을 읽기 전용으로 한 번 더 매핑한다 (트랜잭션 안에서는 [event] 를 본다) */
    @Column(name = "event_id", insertable = false, updatable = false)
    val eventId: Long? = null,

    @Column(nullable = false, length = 300)
    var title: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    var category: VolunteerCategory,

    @Enumerated(EnumType.STRING)
    @Column(name = "category_override", length = 30)
    var categoryOverride: VolunteerCategory? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: VolunteerStatus,

    @Column(nullable = false)
    var hidden: Boolean = false,

    @Column(nullable = false)
    var listed: Boolean = false,

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    var region: WorkRegion? = null,

    @Column(length = 40)
    var sigungu: String? = null,

    @Column(length = 300)
    var place: String? = null,

    @Column(length = 300)
    var address: String? = null,

    var latitude: Double? = null,

    var longitude: Double? = null,

    @Enumerated(EnumType.STRING)
    @Column(name = "location_precision", length = 20)
    var locationPrecision: VolunteerLocationPrecision? = null,

    @Column(name = "recruit_start_date")
    var recruitStartDate: LocalDate? = null,

    @Column(name = "recruit_end_date", nullable = false)
    var recruitEndDate: LocalDate = NO_DEADLINE,

    @Column(name = "activity_start_date")
    var activityStartDate: LocalDate? = null,

    @Column(name = "activity_end_date")
    var activityEndDate: LocalDate? = null,

    @Column(length = 7)
    var weekdays: String? = null,

    @Column(name = "time_slots", length = 3)
    var timeSlots: String? = null,

    @Column(nullable = false)
    var online: Boolean = false,

    @Embedded
    var traits: VolunteerTraits = VolunteerTraits(),

    @Column(name = "recruit_count")
    var recruitCount: Int? = null,

    @Column(name = "applied_count")
    var appliedCount: Int? = null,

    @Column(name = "open_posting_count", nullable = false)
    var openPostingCount: Int = 0,

    @Column(name = "source_mask", nullable = false)
    var sourceMask: Int = 0,

    @Column(length = 300)
    var summary: String? = null,

    /** DU-IT 행사 포스터 ([refresh] 가 옮겨 둔다) */
    @Column(columnDefinition = "TEXT")
    var thumbnail: String? = null,

    @Column(name = "first_posted_at", nullable = false)
    var firstPostedAt: LocalDateTime,

    @Column(name = "last_posted_at", nullable = false)
    var lastPostedAt: LocalDateTime,

    @Column(name = "reopened_at")
    var reopenedAt: LocalDateTime? = null,

    /** 알림을 처리한 때. 처음 열리거나 다시 열린 카드를 분류가 정해진 뒤 한 번 알린다 (VolunteerNotificationService) */
    @Column(name = "alerted_at")
    var alertedAt: LocalDateTime? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    val sources: List<VolunteerSource> get() = VolunteerSource.fromMask(sourceMask)

    /** 마감일을 모르면 null (정렬용 값 [NO_DEADLINE] 을 숨긴다) */
    val knownRecruitEndDate: LocalDate? get() = recruitEndDate.takeIf { it != NO_DEADLINE }

    /**
     * 묶인 공고·행사로부터 계산한 값으로 바꾼다.
     * 마감했던 카드가 다시 모집을 시작하면 [reopenedAt] 을 남긴다 (북마크·구독 알림).
     */
    fun refresh(facts: VolunteerProgramFacts, now: LocalDateTime) {
        if (status == VolunteerStatus.CLOSED && facts.status.isActive && id != null) reopenedAt = now
        organization = facts.organization
        title = facts.title
        category = categoryOverride ?: facts.category
        status = facts.status
        region = facts.region
        sigungu = facts.sigungu
        place = facts.place
        address = facts.address
        latitude = facts.latitude
        longitude = facts.longitude
        locationPrecision = facts.locationPrecision
        recruitStartDate = facts.recruitStartDate
        recruitEndDate = facts.recruitEndDate ?: NO_DEADLINE
        activityStartDate = facts.activityStartDate
        activityEndDate = facts.activityEndDate
        weekdays = facts.weekdays
        timeSlots = facts.timeSlots
        online = facts.online
        traits = facts.traits
        recruitCount = facts.recruitCount
        appliedCount = facts.appliedCount
        openPostingCount = facts.openPostingCount
        sourceMask = facts.sourceMask
        summary = facts.summary
        thumbnail = facts.thumbnail
        firstPostedAt = facts.firstPostedAt
        lastPostedAt = facts.lastPostedAt
        relist()
    }

    /** 아직 알리지 않았거나, 알린 뒤 마감했다가 다시 열렸다 */
    val awaitingAlert: Boolean
        get() {
            val alerted = alertedAt ?: return true
            return reopenedAt?.let { it > alerted } == true
        }

    fun markAlerted(now: LocalDateTime) {
        alertedAt = now
    }

    fun hide(hidden: Boolean) {
        this.hidden = hidden
        relist()
    }

    fun overrideCategory(category: VolunteerCategory?, computed: VolunteerCategory) {
        categoryOverride = category
        this.category = category ?: computed
    }

    fun attachEvent(event: Event) {
        check(this.event == null) { "이미 행사가 연결된 카드입니다: programId=$id" }
        this.event = event
    }

    fun detachEvent() {
        event = null
    }

    private fun relist() {
        listed = !hidden && status.isActive && !traits.youthOnly
    }

    companion object {
        /** 마감일을 모르는 카드의 정렬용 마감일 (마감순에서 맨 뒤) */
        val NO_DEADLINE: LocalDate = LocalDate.of(9999, 12, 31)
    }
}

/** 카드에 둘 계산값 ([VolunteerProgram.refresh]) */
data class VolunteerProgramFacts(
    val organization: VolunteerOrganization,
    val title: String,
    val category: VolunteerCategory,
    val status: VolunteerStatus,
    val region: WorkRegion?,
    val sigungu: String?,
    val place: String?,
    val address: String?,
    val latitude: Double?,
    val longitude: Double?,
    val locationPrecision: VolunteerLocationPrecision?,
    val recruitStartDate: LocalDate?,
    val recruitEndDate: LocalDate?,
    val activityStartDate: LocalDate?,
    val activityEndDate: LocalDate?,
    val weekdays: String?,
    val timeSlots: String?,
    val online: Boolean,
    val traits: VolunteerTraits,
    val recruitCount: Int?,
    val appliedCount: Int?,
    val openPostingCount: Int,
    val sourceMask: Int,
    val summary: String?,
    val thumbnail: String? = null,
    val firstPostedAt: LocalDateTime,
    val lastPostedAt: LocalDateTime,
)
