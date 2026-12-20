package duit.server.domain.volunteer.entity

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.source.VolunteerDetail
import duit.server.domain.volunteer.dto.source.VolunteerListing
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
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 출처 공고 한 건 (1365 프로그램, VMS 모집글). 카드([program])에 묶여 피드에 나온다.
 *
 * 값은 두 단계로 채운다.
 *  - 목록([applyListing]): 매 수집마다. 제목, 날짜, 인원, 상태처럼 자주 바뀌는 값.
 *  - 상세([applyDetail]): 관련 분류만, 처음 한 번과 주기적으로. 본문, 좌표, 요일, 자격 요건.
 * 목록과 상세에 함께 있는 값(기관명, 주소)은 상세를 읽은 뒤로는 상세 값을 둔다. 인원·날짜는 더 자주 읽는 목록 값을 둔다.
 */
@Entity
@EntityListeners(AuditingEntityListener::class)
@Table(
    name = "volunteer_postings",
    uniqueConstraints = [UniqueConstraint(name = "uk_volunteer_postings_source", columnNames = ["source", "source_id"])],
    indexes = [
        Index(name = "idx_volunteer_postings_program", columnList = "program_id, status"),
        Index(name = "idx_volunteer_postings_series", columnList = "series_key"),
        Index(name = "idx_volunteer_postings_title", columnList = "title_key"),
        Index(name = "idx_volunteer_postings_detail_due", columnList = "source, detail_due_at"),
        Index(name = "idx_volunteer_postings_content", columnList = "content_key"),
        Index(name = "idx_volunteer_postings_status_deadline", columnList = "status, recruit_end_date"),
    ],
)
class VolunteerPosting(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "program_id", nullable = false)
    var program: VolunteerProgram,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    val source: VolunteerSource,

    @Column(name = "source_id", nullable = false, length = 30, updatable = false)
    val sourceId: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    var status: VolunteerStatus = VolunteerStatus.OPEN,

    @Column(nullable = false, length = 300)
    var title: String,

    @Column(name = "organization_name", nullable = false, length = 200)
    var organizationName: String,

    @Column(name = "registrant_name", length = 200)
    var registrantName: String? = null,

    @Column(name = "registrant_code", length = 20)
    var registrantCode: String? = null,

    @Column(name = "series_key", nullable = false, length = 300)
    var seriesKey: String,

    @Column(name = "title_key", nullable = false, length = 300)
    var titleKey: String,

    @Column(name = "service_field", length = 100)
    var serviceField: String? = null,

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    var region: WorkRegion? = null,

    @Column(name = "district_code", length = 10)
    var districtCode: String? = null,

    @Column(length = 40)
    var sigungu: String? = null,

    @Column(length = 300)
    var place: String? = null,

    @Column(length = 300)
    var address: String? = null,

    var latitude: Double? = null,

    var longitude: Double? = null,

    @Column(name = "recruit_start_date")
    var recruitStartDate: LocalDate? = null,

    @Column(name = "recruit_end_date")
    var recruitEndDate: LocalDate? = null,

    @Column(name = "activity_start_date")
    var activityStartDate: LocalDate? = null,

    @Column(name = "activity_end_date")
    var activityEndDate: LocalDate? = null,

    @Column(name = "activity_start_time")
    var activityStartTime: LocalTime? = null,

    @Column(name = "activity_end_time")
    var activityEndTime: LocalTime? = null,

    @Column(length = 7)
    var weekdays: String? = null,

    @Column(name = "schedule_text", length = 200)
    var scheduleText: String? = null,

    var recurring: Boolean? = null,

    @Column(nullable = false)
    var online: Boolean = false,

    @Column(name = "recruit_count")
    var recruitCount: Int? = null,

    @Column(name = "applied_count")
    var appliedCount: Int? = null,

    @Column(name = "adult_allowed")
    var adultAllowed: Boolean? = null,

    @Column(name = "youth_allowed")
    var youthAllowed: Boolean? = null,

    @Column(name = "group_allowed")
    var groupAllowed: Boolean? = null,

    @Column(name = "family_allowed")
    var familyAllowed: Boolean? = null,

    @Column(name = "min_age")
    var minAge: Int? = null,

    @Column(name = "max_age")
    var maxAge: Int? = null,

    @Column(length = 20)
    var gender: String? = null,

    @Column(name = "target_group", length = 200)
    var targetGroup: String? = null,

    @Column(length = 1000)
    var requirements: String? = null,

    @Column(name = "pre_training", length = 500)
    var preTraining: String? = null,

    @Column(columnDefinition = "TEXT")
    var content: String? = null,

    @Column(name = "content_truncated", nullable = false)
    var contentTruncated: Boolean = false,

    @Column(name = "content_key", length = 64)
    var contentKey: String? = null,

    @Column(length = 40)
    var phone: String? = null,

    @Column(name = "source_url", nullable = false, length = 500)
    var sourceUrl: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    var category: VolunteerCategory = VolunteerCategory.OTHER,

    @Embedded
    var traits: VolunteerTraits = VolunteerTraits(),

    @Column(name = "classification_reason", length = 100)
    var classificationReason: String? = null,

    @Column(name = "classifier_version", nullable = false)
    var classifierVersion: Int = 0,

    @Column(name = "list_hash", nullable = false, length = 64)
    var listHash: String,

    @Column(name = "detail_fetched_at")
    var detailFetchedAt: LocalDateTime? = null,

    @Column(name = "detail_due_at")
    var detailDueAt: LocalDateTime? = null,

    @Column(name = "detail_failures", nullable = false)
    var detailFailures: Int = 0,

    @Column(name = "first_seen_at", nullable = false, updatable = false)
    val firstSeenAt: LocalDateTime,

    @Column(name = "closed_at")
    var closedAt: LocalDateTime? = null,

    @CreatedDate
    @Column(nullable = false, updatable = false)
    var createdAt: LocalDateTime = LocalDateTime.now(),

    @LastModifiedDate
    @Column(nullable = false)
    var updatedAt: LocalDateTime = LocalDateTime.now(),
) {
    val hasDetail: Boolean get() = detailFetchedAt != null

    /**
     * 출처에 올라온 때의 근삿값: 모집 시작일과 처음 본 때 중 이른 쪽.
     * 처음 수집할 때 이미 올라 있던 공고가 모두 "방금 올라온" 공고가 되지 않게 한다.
     */
    val postedAt: LocalDateTime
        get() = recruitStartDate?.atStartOfDay()?.takeIf { it < firstSeenAt } ?: firstSeenAt

    /**
     * 목록 값을 옮긴다. 상세를 읽은 뒤에는 상세가 더 정확한 값(기관명, 주소, 지역)을 두고, 목록에만 있거나 더 자주 바뀌는 값만 바꾼다.
     * @return 상태가 바뀌었으면 true
     */
    /**
     * 목록 값은 그대로인데 키 만드는 규칙이 바뀌었으면 키만 고친다 (다음 공고가 이 회차 카드를 찾도록).
     * @return 키가 바뀌었으면 true
     */
    fun rekey(seriesKey: String, titleKey: String): Boolean {
        if (this.seriesKey == seriesKey && this.titleKey == titleKey) return false
        this.seriesKey = seriesKey
        this.titleKey = titleKey
        return true
    }

    fun applyListing(listing: VolunteerListing, seriesKey: String, titleKey: String, today: LocalDate, now: LocalDateTime): Boolean {
        require(listing.source == source && listing.sourceId == sourceId) { "다른 공고의 목록 값입니다: ${listing.source}/${listing.sourceId}" }
        title = listing.title.take(TITLE_LENGTH)
        this.seriesKey = seriesKey
        this.titleKey = titleKey
        registrantName = listing.registrantName?.take(NAME_LENGTH)
        registrantCode = listing.registrantCode
        serviceField = listing.serviceField?.take(100) ?: serviceField
        districtCode = listing.districtCode ?: districtCode
        sourceUrl = listing.sourceUrl
        listHash = listing.hash
        if (!hasDetail) {
            organizationName = listing.organizationName.take(NAME_LENGTH)
            region = listing.region ?: region
            sigungu = listing.sigungu ?: sigungu
            place = listing.place?.take(300) ?: place
            address = listing.address?.take(300) ?: address
            recurring = listing.recurring ?: recurring
        }
        listing.recruitStartDate?.let { if (!hasDetail || source != VolunteerSource.VMS) recruitStartDate = it }
        listing.recruitEndDate?.let { recruitEndDate = it }
        listing.activityStartDate?.let { activityStartDate = it }
        listing.activityEndDate?.let { activityEndDate = it }
        listing.activityStartTime?.let { activityStartTime = it }
        listing.activityEndTime?.let { activityEndTime = it }
        listing.recruitCount?.let { recruitCount = it }
        listing.appliedCount?.let { appliedCount = it }
        listing.adultAllowed?.let { adultAllowed = it }
        listing.youthAllowed?.let { youthAllowed = it }
        if (weekdays == null) weekdays = Weekdays.ofPeriod(activityStartDate, activityEndDate)
        return changeStatus(deriveStatus(listing.open, today), now)
    }

    /**
     * 상세 값을 옮긴다. 담당자 이름·이메일은 [VolunteerDetail] 에 없다.
     * @return 상태가 바뀌었으면 true
     */
    fun applyDetail(detail: VolunteerDetail, today: LocalDate, now: LocalDateTime, nextDueAt: LocalDateTime?): Boolean {
        detail.organizationName?.takeIf(String::isNotBlank)?.let { organizationName = it.take(NAME_LENGTH) }
        detail.serviceField?.let { serviceField = it.take(100) }
        detail.region?.let { region = it }
        detail.sigungu?.let { sigungu = it }
        detail.place?.let { place = it.take(300) }
        detail.address?.let { address = it.take(300) }
        if (detail.latitude != null && detail.longitude != null) {
            latitude = detail.latitude
            longitude = detail.longitude
        }
        detail.recruitStartDate?.let { recruitStartDate = it }
        detail.recruitEndDate?.let { recruitEndDate = it }
        detail.activityStartDate?.let { activityStartDate = it }
        detail.activityEndDate?.let { activityEndDate = it }
        detail.activityStartTime?.let { activityStartTime = it }
        detail.activityEndTime?.let { activityEndTime = it }
        weekdays = Weekdays.normalize(detail.weekdays) ?: Weekdays.ofPeriod(activityStartDate, activityEndDate) ?: weekdays
        detail.scheduleText?.let { scheduleText = it.take(200) }
        detail.recurring?.let { recurring = it }
        detail.online?.let { online = it }
        if (recruitCount == null) recruitCount = detail.recruitCount
        if (appliedCount == null) appliedCount = detail.appliedCount
        detail.adultAllowed?.let { adultAllowed = it }
        detail.youthAllowed?.let { youthAllowed = it }
        detail.groupAllowed?.let { groupAllowed = it }
        detail.familyAllowed?.let { familyAllowed = it }
        minAge = detail.minAge
        maxAge = detail.maxAge
        gender = detail.gender?.take(20)
        targetGroup = detail.targetGroup?.take(200)
        requirements = detail.requirements?.take(1000)
        preTraining = detail.preTraining?.take(500)
        content = detail.content
        contentTruncated = detail.contentTruncated
        phone = detail.phone?.take(40)
        detailFetchedAt = now
        detailDueAt = nextDueAt
        detailFailures = 0
        val sourceOpen = status != VolunteerStatus.CLOSED && !detail.closed
        return changeStatus(deriveStatus(sourceOpen, today), now)
    }

    /** 상세를 읽지 못했다. [retryAt] 이 null 이면 더 읽지 않는다 */
    fun failDetail(retryAt: LocalDateTime?) {
        detailFailures += 1
        detailDueAt = retryAt
    }

    /**
     * 목록에 없는 지역 값을 다른 데서 채운다 (VMS 기관 주소, 1365 시군구 코드에서 배운 이름).
     * 상세를 읽은 공고는 상세 값을 둔다.
     */
    fun locate(region: WorkRegion?, sigungu: String?) {
        if (hasDetail) return
        region?.let { this.region = it }
        sigungu?.let { this.sigungu = it.take(40) }
    }

    fun scheduleDetail(at: LocalDateTime?) {
        detailDueAt = at
    }

    fun classify(category: VolunteerCategory, traits: VolunteerTraits, reason: String?, version: Int) {
        this.category = category
        this.traits = traits
        this.classificationReason = reason?.take(100)
        this.classifierVersion = version
    }

    fun changeContentKey(contentKey: String?) {
        this.contentKey = contentKey
    }

    fun moveTo(program: VolunteerProgram) {
        this.program = program
    }

    /** 출처 목록에서 사라졌다 (마감·삭제) */
    fun close(now: LocalDateTime): Boolean = changeStatus(VolunteerStatus.CLOSED, now)

    /** 날짜가 지나 상태가 바뀌는지 본다 (모집 예정 → 모집 중 → 마감). 출처가 마감한 공고는 그대로 둔다 */
    fun refreshStatus(today: LocalDate, now: LocalDateTime): Boolean =
        status != VolunteerStatus.CLOSED && changeStatus(deriveStatus(sourceOpen = true, today), now)

    /**
     * 출처가 모집 중이라고 해도, 마감일이 지났거나 마감일 없이 반년 넘게 올라 있는 공고는 마감으로 본다
     * (VMS 는 2010년 공고도 "모집중" 으로 남아 있다).
     */
    fun deriveStatus(sourceOpen: Boolean, today: LocalDate): VolunteerStatus {
        val end = recruitEndDate
        val start = recruitStartDate
        return when {
            !sourceOpen -> VolunteerStatus.CLOSED
            end != null && end < today -> VolunteerStatus.CLOSED
            end == null && start != null && start < today.minusDays(STALE_WITHOUT_DEADLINE_DAYS) -> VolunteerStatus.CLOSED
            start != null && start > today -> VolunteerStatus.UPCOMING
            else -> VolunteerStatus.OPEN
        }
    }

    private fun changeStatus(next: VolunteerStatus, now: LocalDateTime): Boolean {
        if (next == status) return false
        closedAt = if (next == VolunteerStatus.CLOSED) now else null
        status = next
        return true
    }

    companion object {
        const val TITLE_LENGTH = 300
        const val NAME_LENGTH = 200
        const val STALE_WITHOUT_DEADLINE_DAYS = 180L

        fun create(
            listing: VolunteerListing,
            program: VolunteerProgram,
            seriesKey: String,
            titleKey: String,
            today: LocalDate,
            now: LocalDateTime,
        ): VolunteerPosting = VolunteerPosting(
            program = program,
            source = listing.source,
            sourceId = listing.sourceId,
            title = listing.title.take(TITLE_LENGTH),
            organizationName = listing.organizationName.take(NAME_LENGTH),
            seriesKey = seriesKey,
            titleKey = titleKey,
            sourceUrl = listing.sourceUrl,
            listHash = listing.hash,
            firstSeenAt = now,
        ).apply { applyListing(listing, seriesKey, titleKey, today, now) }
    }
}
