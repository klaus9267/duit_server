package duit.server.domain.volunteer.service

import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerCenter
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.repository.DueDetail
import duit.server.domain.volunteer.repository.VolunteerCenterRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.service.classify.VolunteerClassifier
import duit.server.domain.volunteer.service.classify.VolunteerRegions
import duit.server.infrastructure.external.volunteer.vms.VmsCenter
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/**
 * 수집 결과를 DB 에 쓴다. 메서드 하나가 짧은 트랜잭션 하나다 — 외부 호출은 [VolunteerSyncService] 가 트랜잭션 밖에서 한다.
 *
 * 상세 읽기 일정:
 *  - 처음: 출처가 모집 중이라 하고 상세를 읽을 분류([VolunteerCategory.DETAIL_WORTHY])면 바로
 *  - 다시: 모집 중·예정인 동안 1365 는 [V1365_REFRESH], VMS 는 [VMS_REFRESH] 마다. 1365 목록 값이 바뀌면 바로
 *  - 실패: 다음 날 다시, [MAX_DETAIL_FAILURES] 번 실패하면 그만
 */
@Component
class VolunteerSyncWriter(
    private val postingRepository: VolunteerPostingRepository,
    private val centerRepository: VolunteerCenterRepository,
    private val matcher: VolunteerProgramMatcher,
    private val regrouper: VolunteerProgramRegrouper,
    private val aggregator: VolunteerProgramAggregator,
    private val districts: VolunteerDistricts,
) {
    /**
     * 목록 한 조각을 반영한다. 새 공고는 카드에 묶어 만들고, 있던 공고는 목록 값이 바뀐 것만 고친다.
     * 출처가 마감한 새 공고는 상세를 읽을 분류만 남긴다 (기관의 지난 모집 이력).
     */
    @Transactional
    fun applyListings(listings: List<VolunteerListing>, now: LocalDateTime): ListingWriteResult {
        if (listings.isEmpty()) return ListingWriteResult()
        val source = listings.first().source
        require(listings.all { it.source == source }) { "출처가 섞인 목록입니다" }
        val today = now.toLocalDate()
        val existing = postingRepository.findAllBySourceAndSourceIdIn(source, listings.map { it.sourceId })
            .associateBy { it.sourceId }
        val centers = centersOf(listings)
        val touched = mutableSetOf<Long>()
        var updated = 0

        listings.filter { it.sourceId in existing }.forEach { listing ->
            val posting = existing.getValue(listing.sourceId)
            val keys = VolunteerProgramMatcher.Keys.of(listing)
            if (posting.listHash == listing.hash) {
                if (posting.rekey(keys.series, keys.title)) touched += posting.program.id!!
                return@forEach
            }
            posting.applyListing(listing, keys.series, keys.title, today, now)
            locate(posting, listing, centers)
            VolunteerPostingClassifier.classify(posting, centerOf(listing, centers))
            if (source == VolunteerSource.V1365 && posting.status.isActive && posting.category in VolunteerCategory.DETAIL_WORTHY) {
                posting.scheduleDetail(now)
            } else if (shouldReadFirstDetail(posting, listing.open)) {
                posting.scheduleDetail(now)
            }
            touched += posting.program.id!!
            updated++
        }

        val fresh = listings.filter { it.sourceId !in existing }
            .map { it to VolunteerPostingClassifier.classify(it, centers) }
            .filter { (listing, classification) -> listing.open || classification.category in VolunteerCategory.DETAIL_WORTHY }
        val programs = matcher.assign(fresh.map { it.first }, now)
        val created = fresh.map { (listing, classification) ->
            val keys = VolunteerProgramMatcher.Keys.of(listing)
            VolunteerPosting.create(listing, programs.getValue(listing.sourceId), keys.series, keys.title, today, now).apply {
                classify(classification.category, classification.traits, classification.reason, VolunteerClassifier.VERSION)
                locate(this, listing, centers)
                if (shouldReadFirstDetail(this, listing.open)) scheduleDetail(now)
            }
        }
        postingRepository.saveAll(created)
        touched += programs.values.map { it.id!! }

        aggregator.refresh(touched, now)
        return ListingWriteResult(created = created.size, updated = updated, skipped = listings.size - fresh.size - existing.size)
    }

    /**
     * 출처 목록 전체(빠짐없이 읽은 것)에 없는 공고를 마감한다.
     * 목록이 지금 모집 중인 공고의 절반도 안 되면 출처 쪽 사고로 보고 마감하지 않는다.
     */
    @Transactional
    fun closeMissing(source: VolunteerSource, seenIds: Set<String>, now: LocalDateTime): ReconcileResult {
        val activeIds = postingRepository.findActiveSourceIds(source)
        val missing = activeIds.filterNot(seenIds::contains)
        if (missing.isEmpty()) return ReconcileResult(closed = 0, guarded = false)
        if (seenIds.size < activeIds.size * MIN_SNAPSHOT_RATIO) return ReconcileResult(closed = 0, guarded = true, missing = missing.size)
        val touched = mutableSetOf<Long>()
        missing.chunked(IN_CLAUSE_CHUNK_SIZE).forEach { ids ->
            postingRepository.findAllBySourceAndSourceIdIn(source, ids).forEach { posting ->
                if (posting.close(now)) touched += posting.program.id!!
            }
        }
        aggregator.refresh(touched, now)
        return ReconcileResult(closed = touched.size, guarded = false, missing = missing.size)
    }

    /**
     * 상세를 읽을 공고. 처음 읽는 공고(새 공고 알림이 분류를 기다린다)를 갱신보다 먼저,
     * 그 안에서 간호 > 의료 현장 > 건강 캠페인 > 돌봄, 마감이 가까운 순
     */
    @Transactional(readOnly = true)
    fun dueDetails(source: VolunteerSource, now: LocalDateTime, limit: Int): List<DueDetail> =
        postingRepository.findDueDetails(source, now)
            .sortedWith(
                compareBy<DueDetail> { it.fetchedAt != null }
                    .thenBy { it.category.ordinal }
                    .thenBy(nullsLast()) { it.recruitEndDate }
                    .thenBy { it.dueAt }
            )
            .take(limit)

    /**
     * 상세를 읽은 결과를 반영한다. 일일 한도에 닿았으면 아무것도 하지 않는다.
     * 처음 읽은 상세로 카드를 다시 본다 ([regroup]). 다시 읽을 때는 보지 않는다 — 관리자가 고친 카드를 되돌리지 않는다.
     */
    @Transactional
    fun applyDetail(postingId: Long, result: VolunteerDetailResult, now: LocalDateTime) {
        val posting = postingRepository.findById(postingId).orElse(null) ?: return
        when (result) {
            is VolunteerDetailResult.Found -> {
                val firstDetail = posting.detailFetchedAt == null
                posting.applyDetail(result.detail, now.toLocalDate(), now, null)
                posting.scheduleDetail(nextRefresh(posting, now))
                VolunteerPostingClassifier.classify(posting, posting.registrantCode?.let(::centerOf))
                if (firstDetail) regroup(posting, now) else aggregator.refresh(listOf(posting.program.id!!), now)
            }
            VolunteerDetailResult.Missing -> posting.failDetail(retryAfterFailure(posting, now))
            VolunteerDetailResult.QuotaExhausted -> Unit
        }
    }

    /**
     * 목록만으로는 지역·주소·날짜가 모자라 잘못 정한 카드를 바로잡는다.
     * 이름만 닮은 다른 곳과 묶였으면 떼어 내고, 다른 출처에 올라온 같은 공고의 카드가 있으면 그 카드와 합친다.
     */
    private fun regroup(posting: VolunteerPosting, now: LocalDateTime) {
        val misplaced = matcher.misplacedPostings(posting)
        val program = if (misplaced.isEmpty()) posting.program else regrouper.split(misplaced, now)
        val counterpart = matcher.crossSourceProgramFor(posting)
        when {
            counterpart != null -> regrouper.merge(program, counterpart, now)
            misplaced.isEmpty() -> aggregator.refresh(listOf(program.id!!), now)
        }
    }

    /** 상세를 읽다 오류가 났다 (네트워크, 파싱) */
    @Transactional
    fun failDetail(postingId: Long, now: LocalDateTime) {
        postingRepository.findById(postingId).ifPresent { it.failDetail(retryAfterFailure(it, now)) }
    }

    /** 날짜가 지나 바뀐 상태(예정 → 모집 중 → 마감)를 반영한다 */
    @Transactional
    fun refreshStatuses(now: LocalDateTime): Int {
        val today = now.toLocalDate()
        val touched = postingRepository.findStatusChangeCandidates(today, today.minusDays(VolunteerPosting.STALE_WITHOUT_DEADLINE_DAYS))
            .filter { it.refreshStatus(today, now) }
            .mapTo(mutableSetOf()) { it.program.id!! }
        aggregator.refresh(touched, now)
        return touched.size
    }

    /** 분류 규칙이 바뀐 뒤([VolunteerClassifier.VERSION]) 예전 규칙으로 분류한 공고를 다시 분류한다 */
    @Transactional
    fun reclassifyOutdated(now: LocalDateTime, limit: Int = RECLASSIFY_CHUNK_SIZE): Int {
        val postings = postingRepository.findOutdatedClassifications(VolunteerClassifier.VERSION, VolunteerStatus.CLOSED, PageRequest.of(0, limit))
        if (postings.isEmpty()) return 0
        val centers = centerRepository.findAllByCenterCodeIn(postings.mapNotNull { it.registrantCode }.distinct())
            .associateBy { it.centerCode }
        postings.forEach { posting ->
            VolunteerPostingClassifier.classify(posting, posting.registrantCode?.let(centers::get))
            if (shouldReadFirstDetail(posting, posting.status.isActive)) posting.scheduleDetail(now)
        }
        aggregator.refresh(postings.map { it.program.id!! }, now)
        return postings.size
    }

    /** VMS 기관(센터) 목록 한 조각을 넣거나 고친다 */
    @Transactional
    fun upsertCenters(centers: List<VmsCenter>): Int {
        val existing = centerRepository.findAllByCenterCodeIn(centers.map { it.code }).associateBy { it.centerCode }
        var changed = 0
        val created = centers.filter { center ->
            val found = existing[center.code] ?: return@filter true
            if (found.update(center.name.take(200), center.typeName?.take(60), center.areaName?.take(20), center.address?.take(300), center.phone?.take(40))) changed++
            false
        }.map { VolunteerCenter(centerCode = it.code, name = it.name.take(200), typeName = it.typeName?.take(60), areaName = it.areaName?.take(20), address = it.address?.take(300), phone = it.phone?.take(40)) }
        centerRepository.saveAll(created)
        return changed + created.size
    }

    @Transactional(readOnly = true)
    fun centerAreaNames(): List<String> = centerRepository.findAreaNames()

    private fun centersOf(listings: List<VolunteerListing>): Map<String, VolunteerCenter> {
        val codes = listings.flatMap { listOfNotNull(it.registrantCode, it.requestCode) }.distinct()
        if (codes.isEmpty() || listings.first().source != VolunteerSource.VMS) return emptyMap()
        return codes.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap(centerRepository::findAllByCenterCodeIn).associateBy { it.centerCode }
    }

    private fun centerOf(code: String): VolunteerCenter? = centerRepository.findAllByCenterCodeIn(listOf(code)).firstOrNull()

    private fun centerOf(listing: VolunteerListing, centers: Map<String, VolunteerCenter>): VolunteerCenter? =
        listing.registrantCode?.let(centers::get) ?: listing.requestCode?.let(centers::get)

    /**
     * 목록에 없는 지역 값을 채운다.
     *  - VMS: 요청 기관(없으면 등록 기관) 주소의 시도·시군구 (목록의 지역은 등록한 센터의 지역이다)
     *  - 1365: 시군구 코드에서 배운 이름
     */
    private fun locate(posting: VolunteerPosting, listing: VolunteerListing, centers: Map<String, VolunteerCenter>) {
        when (listing.source) {
            VolunteerSource.VMS -> {
                val address = (listing.requestCode?.let(centers::get) ?: listing.registrantCode?.let(centers::get))?.address
                posting.locate(VolunteerRegions.ofText(address), VolunteerRegions.sigunguOf(address))
            }
            VolunteerSource.V1365 -> if (posting.sigungu == null) posting.locate(null, districts.sigunguOf(listing.districtCode))
            VolunteerSource.DUIT -> Unit
        }
    }

    private fun shouldReadFirstDetail(posting: VolunteerPosting, sourceOpen: Boolean): Boolean =
        sourceOpen && !posting.hasDetail && posting.detailDueAt == null && posting.detailFailures == 0 &&
            posting.category in VolunteerCategory.DETAIL_WORTHY

    private fun nextRefresh(posting: VolunteerPosting, now: LocalDateTime): LocalDateTime? =
        if (posting.status == VolunteerStatus.CLOSED) null
        else now.plus(if (posting.source == VolunteerSource.V1365) V1365_REFRESH else VMS_REFRESH)

    private fun retryAfterFailure(posting: VolunteerPosting, now: LocalDateTime): LocalDateTime? =
        if (posting.detailFailures + 1 >= MAX_DETAIL_FAILURES) null else now.plus(FAILURE_RETRY)

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private const val RECLASSIFY_CHUNK_SIZE = 500
        private const val MIN_SNAPSHOT_RATIO = 0.5
        const val MAX_DETAIL_FAILURES = 3
        private val V1365_REFRESH: Duration = Duration.ofDays(7)
        private val VMS_REFRESH: Duration = Duration.ofDays(14)
        private val FAILURE_RETRY: Duration = Duration.ofDays(1)
    }
}

data class ListingWriteResult(val created: Int = 0, val updated: Int = 0, val skipped: Int = 0) {
    operator fun plus(other: ListingWriteResult) =
        ListingWriteResult(created + other.created, updated + other.updated, skipped + other.skipped)
}

data class ReconcileResult(val closed: Int, val guarded: Boolean, val missing: Int = 0)
