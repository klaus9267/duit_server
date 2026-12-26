package duit.server.domain.job.service

import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobSyncState
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.reading.JobTraitReader
import duit.server.domain.job.repository.JobCompanyRepository
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.domain.job.repository.JobSyncStateRepository
import duit.server.domain.subscription.service.SubscriptionNotificationService
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 수집 결과를 DB 에 반영한다. 출처 하나를 트랜잭션 하나로 처리하고, 외부 API 호출은 이 클래스 밖([JobSyncService])에서 끝낸다.
 * 외부 API 를 기다리는 동안 DB 커넥션을 잡지 않기 위해서다.
 */
@Service
@Transactional(readOnly = true)
class JobSyncWriter(
    private val jobCompanyRepository: JobCompanyRepository,
    private val jobPostingRepository: JobPostingRepository,
    private val jobSyncStateRepository: JobSyncStateRepository,
    private val subscriptionNotificationService: SubscriptionNotificationService,
    private val alarmRepository: AlarmRepository,
) {
    companion object {
        private const val SNAPSHOT_DROP_GUARD_FACTOR = 2L
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private const val MASS_CHANGE_COUNT = 20
        private const val MASS_CHANGE_RATIO = 0.3
    }

    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    fun write(sourceType: SourceType, batch: JobFetchBatch, snapshotStartedAt: LocalDateTime): JobSyncOutcome {
        // 배포 중 두 서버가 함께 동기화하면 뒤의 서버는 앞의 반영이 끝난 값과 견준다. 같은 변경을 두 번 알리지 않는다
        jobSyncStateRepository.lock(sourceType)
        // 지운 공고가 빠진 공고로 세어져 급감 감지에 걸리지 않게 먼저 지운다
        removeAll(sourceType, batch.removedExternalIds)
        val guard = checkSnapshot(sourceType, batch, snapshotStartedAt)
        val (createdIds, changes) = upsertAll(sourceType, batch.postings)
        val reconciled = guard is SnapshotGuard.Reconcile
        if (reconciled) reconcile(sourceType, batch, snapshotStartedAt)

        jobSyncStateRepository.findById(sourceType).orElse(null)?.apply {
            lastSyncedAt = snapshotStartedAt
            if (reconciled) lastFullSyncAt = snapshotStartedAt
        } ?: jobSyncStateRepository.save(
            JobSyncState(
                sourceType,
                lastSyncedAt = snapshotStartedAt,
                lastFullSyncAt = snapshotStartedAt.takeIf { reconciled },
            )
        )

        return JobSyncOutcome(createdIds, changes, (guard as? SnapshotGuard.Dropped)?.drop)
    }

    /**
     * 출처마다, 앞선(우선) 출처에 같은 공고가 있는 활성 공고에 그 공고 ID 를 표시하고 더는 겹치지 않으면 표시를 지운다.
     * 겹친 공고가 다시 더 앞선 출처와 겹치면 맨 앞 공고를 가리킨다 (병원 → 잡알리오 → 고용24 이면 고용24 공고).
     * 수집 출처가 같은 공고라고 알려 준 공고는 기간이 맞으면 따르고, 없으면 [JobPostingDuplicateMatcher] 로 찾는다.
     * @return 현재 겹치는 공고 ID → 맨 앞 출처 공고 ID
     */
    @Transactional
    fun refreshDuplicates(): Map<Long, Long> =
        SourceType.entries.drop(1).fold(emptyMap()) { roots, sourceType ->
            roots + refreshDuplicates(sourceType, SourceType.entries.takeWhile { it != sourceType }, roots)
        }

    private fun refreshDuplicates(
        sourceType: SourceType,
        priorSources: List<SourceType>,
        priorRoots: Map<Long, Long>,
    ): Map<Long, Long> {
        val candidates = jobPostingRepository.findActiveDuplicateCandidates(sourceType)
        if (candidates.isEmpty()) return emptyMap()

        val originals = jobPostingRepository.findActiveDuplicateTargets(
            sourceTypes = priorSources,
            expiresAts = candidates.mapNotNullTo(mutableSetOf()) { it.expiresAt },
            postedFrom = candidates.minOf { it.postedAt }.minusDays(JobPostingDuplicateMatcher.OPEN_ENDED_POSTED_DAYS),
            postedTo = candidates.maxOf { it.postedAt }.plusDays(JobPostingDuplicateMatcher.OPEN_ENDED_POSTED_DAYS),
            ids = candidates.flatMapTo(mutableSetOf(), JobPostingDuplicateCandidate::duplicateHintIds),
        )
        val originalsById = originals.associateBy(JobPostingDuplicateCandidate::id)
        val hinted = candidates.mapNotNull { candidate ->
            JobPostingDuplicateMatcher.findHinted(candidate, candidate.duplicateHintIds.mapNotNull(originalsById::get))
                ?.let { candidate.id to it }
        }.toMap()
        // 본문을 읽고 짝을 찾은 공고는 제목 규칙에서 뺀다. 같은 병원의 부서별 공고는 병원명·마감일이 같아 제목만으로는 서로 묶인다
        val claimedIds = hinted.values.mapTo(mutableSetOf(), JobPostingDuplicateCandidate::id)
        val originalsByDeadline = originals.filter { it.id !in claimedIds }.groupBy { it.expiresAt?.toLocalDate() }
        val openEnded = originalsByDeadline[null].orEmpty()

        val matched = candidates.associate { candidate ->
            val original = hinted[candidate.id]
                ?: JobPostingDuplicateMatcher.findOriginal(
                    candidate,
                    candidate.expiresAt?.let { originalsByDeadline[it.toLocalDate()] }.orEmpty() + openEnded,
                )
            candidate.id to original?.let { priorRoots[it.id] ?: it.id }
        }

        candidates.filter { matched[it.id] != it.duplicateOfId }
            .groupBy({ matched[it.id] }, JobPostingDuplicateCandidate::id)
            .forEach { (duplicateOfId, ids) -> jobPostingRepository.updateDuplicateOf(ids, duplicateOfId) }

        return matched.mapNotNull { (id, duplicateOfId) -> duplicateOfId?.let { id to it } }.toMap()
    }

    /** 특징을 다시 읽을 공고 ID. [refreshTraits] 를 묶음마다 짧은 트랜잭션으로 부르려고 따로 둔다 */
    fun findIdsToReadTraits(): List<Long> = jobPostingRepository.findIdsToReadTraits()

    /**
     * 공고 글을 다시 읽어 바뀐 특징(기관 종류·경력·근무)만 고친다. 규칙을 고쳐 배포했을 때, 날짜가 바뀌어 지난 졸업 연도의
     * 공고가 되었을 때, 다른 공고가 회사 정보를 바꿨을 때는 공고가 그대로여도 특징이 달라진다.
     * @return 고친 공고 수
     */
    @Transactional
    fun refreshTraits(ids: List<Long>): Int {
        val today = LocalDate.now()
        return jobPostingRepository.findAllWithCompanyByIdIn(ids)
            .mapNotNull { posting ->
                val traits = JobTraitReader.read(posting, today)
                (posting.id!! to traits).takeIf { traits != posting.traits }
            }
            .groupBy({ (_, traits) -> traits }, { (id, _) -> id })
            .entries.sumOf { (traits, changedIds) ->
                jobPostingRepository.updateTraits(changedIds, traits.facilityType, traits.careerBits, traits.shiftBits)
            }
    }

    /**
     * 새로 들어온 활성 공고의 구독 알림을 한 번에 보낸다 (사용자당 푸시 한 건). 같은 공고를 두 번 알리지 않도록
     * 우선 출처와 겹치는 공고, 이전 동기화에서 이미 알린 공고와 겹치는 새 우선 출처 공고는 건너뛴다.
     */
    @Transactional
    fun notifyCreated(createdIds: List<Long>, duplicates: Map<Long, Long>) {
        if (createdIds.isEmpty()) return

        val created = createdIds.toSet()
        val announcedBefore = duplicates.filterKeys { it !in created }.values.toSet()
        val targets = createdIds.filter { it !in duplicates && it !in announcedBefore }
        if (targets.isEmpty()) return

        // 매칭이 회사명·검색 키워드도 보므로 함께 읽어 둔다 (공고마다 추가 조회 방지)
        val postings = targets.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap { ids ->
            jobPostingRepository.findAllWithCompanyByIdIn(ids)
                .also { jobPostingRepository.fetchKeywordLists(ids) }
        }
        subscriptionNotificationService.notifyOnJobPostingsCreated(postings.filter(JobPosting::isActive))
    }

    private fun checkSnapshot(
        sourceType: SourceType,
        batch: JobFetchBatch,
        snapshotStartedAt: LocalDateTime,
    ): SnapshotGuard {
        val skipReason = when {
            !batch.isCompleteSnapshot -> "전체 active ID snapshot이 불완전함"
            batch.activeExternalIds.isEmpty() -> "active ID snapshot이 비어 있음"
            else -> null
        }
        if (skipReason != null) {
            log.warn("{} 누락 공고 비활성화 건너뜀: {}", sourceType, skipReason)
            return SnapshotGuard.Skip
        }

        val currentActiveCount = jobPostingRepository.countBySourceTypeAndIsActiveTrue(sourceType)
        val missingActiveCount = jobPostingRepository.countMissingActivePostings(
            sourceType,
            batch.activeExternalIds,
            snapshotStartedAt,
        )
        if (missingActiveCount * SNAPSHOT_DROP_GUARD_FACTOR > currentActiveCount) {
            log.error(
                "{} 누락 공고 비활성화 건너뜀: snapshot={}, missingActive={}, currentActive={}",
                sourceType,
                batch.activeExternalIds.size,
                missingActiveCount,
                currentActiveCount,
            )
            return SnapshotGuard.Dropped(SnapshotDrop(batch.activeExternalIds.size, missingActiveCount, currentActiveCount))
        }
        return SnapshotGuard.Reconcile
    }

    private fun reconcile(sourceType: SourceType, batch: JobFetchBatch, snapshotStartedAt: LocalDateTime) {
        val deactivated = jobPostingRepository.deactivateMissingActivePostings(
            sourceType,
            batch.activeExternalIds,
            snapshotStartedAt,
        )
        log.info(
            "{} active snapshot 정합화 완료: activeIds={}, deactivated={}",
            sourceType,
            batch.activeExternalIds.size,
            deactivated,
        )
    }

    /**
     * 출처가 게시 중단 요청으로 내린 공고를 지운다. 비활성으로만 두면 상세 조회로 계속 보이기 때문이다.
     * 북마크·첨부·키워드는 공고와 함께 지워지고, 공고를 가리키는 알람은 먼저 지운다.
     */
    private fun removeAll(sourceType: SourceType, externalIds: Set<String>) {
        if (externalIds.isEmpty()) return
        val postings = externalIds.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { jobPostingRepository.findAllBySourceTypeAndWantedAuthNoIn(sourceType, it) }
        if (postings.isEmpty()) return
        val alarms = postings.map { it.id!! }.chunked(IN_CLAUSE_CHUNK_SIZE).sumOf(alarmRepository::deleteByJobPostingIdIn)
        jobPostingRepository.deleteAll(postings)
        log.info("{} 게시 중단 공고 삭제: 공고={}, 알람={}", sourceType, postings.size, alarms)
    }

    /** 공고·회사를 묶음 조회해 공고마다 SELECT 를 날리지 않는다. 새로 저장한 활성 공고와, 덮어쓰기 전과 달라진 진행 중 공고를 돌려준다 */
    private fun upsertAll(sourceType: SourceType, fetched: List<JobFetchResult>): UpsertResult {
        // 같은 공고가 한 묶음에 두 번 오면 두 번째 insert 가 unique 제약에 걸려 출처 전체가 롤백된다. 뒤에 온 값을 쓴다
        val results = fetched.associateBy(JobFetchResult::externalId).values.toList()
        // 갱신할 때 첨부·키워드 목록을 비교하므로 두 목록까지 미리 채워 공고마다 지연 로딩하지 않게 한다
        val existing = results.map(JobFetchResult::externalId)
            .chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { externalIds ->
                jobPostingRepository.findAllByWantedAuthNoIn(externalIds).also { postings ->
                    if (postings.isNotEmpty()) jobPostingRepository.fetchKeywordLists(postings.map { it.id!! })
                }
            }
            .associateBy(JobPosting::wantedAuthNo)
        val companies = CompanyResolver(results.map(JobFetchResult::company))
        val today = LocalDate.now()
        val changes = mutableListOf<JobPostingChange>()
        var stillActive = 0

        val createdIds = results.mapNotNull { result ->
            val company = companies.resolve(result.company)
            when (val posting = existing[result.externalId]) {
                null -> jobPostingRepository.save(
                    JobPosting(
                        wantedAuthNo = result.externalId,
                        sourceType = sourceType,
                        isActive = result.isActive,
                    ).apply {
                        updateWork24Detail(detail = result.detail, company = company)
                        duplicateHintIds = result.duplicateHintIds
                        changeTraits(JobTraitReader.read(this, today))
                    }
                ).takeIf(JobPosting::isActive)?.id
                else -> {
                    if (posting.isActive && result.isActive) {
                        stillActive++
                        JobPostingChangeDetector.detect(posting, result.detail, today)?.let(changes::add)
                    }
                    posting.isActive = result.isActive
                    posting.updateWork24Detail(detail = result.detail, company = company)
                    posting.duplicateHintIds = result.duplicateHintIds
                    posting.changeTraits(JobTraitReader.read(posting, today))
                    null
                }
            }
        }

        log.info(
            "{} job_postings: inserted={}, updated={}, changed={}",
            sourceType,
            results.size - existing.size,
            existing.size,
            changes.size,
        )
        return UpsertResult(createdIds, changes.takeUnless { isMassChange(sourceType, it.size, stillActive) }.orEmpty())
    }

    /** 많은 공고가 한꺼번에 바뀌었다고 나오면 공고가 아니라 수집한 글의 모양이 달라진 것이다. 알리지 않는다 */
    private fun isMassChange(sourceType: SourceType, changed: Int, stillActive: Int): Boolean {
        if (changed <= MASS_CHANGE_COUNT || changed <= stillActive * MASS_CHANGE_RATIO) return false
        log.warn("{} 공고 {}건 중 {}건이 한꺼번에 바뀌어 변경 알림을 건너뜀. 수집한 글의 모양이 달라졌는지 확인 필요", sourceType, stillActive, changed)
        return true
    }

    /** 수집 묶음의 회사를 사업자번호·회사명으로 한 번에 조회해 두고, 새로 만든 회사도 같은 묶음 안에서 재사용한다 */
    private inner class CompanyResolver(profiles: List<CompanyFetchResult>) {
        private val byBusinessNumber: MutableMap<String, Company> =
            profiles.mapNotNullTo(mutableSetOf()) { it.businessNumber?.takeIf(String::isNotBlank) }
                .chunked(IN_CLAUSE_CHUNK_SIZE)
                .flatMap(jobCompanyRepository::findAllByBusinessNumberIn)
                .associateByTo(mutableMapOf()) { it.businessNumber!! }

        // 같은 이름의 회사가 여럿이면 먼저 만든 회사를 쓴다
        private val byName: MutableMap<String, MutableList<Company>> =
            profiles.mapNotNullTo(mutableSetOf()) { it.corpNm?.takeIf(String::isNotBlank) }
                .chunked(IN_CLAUSE_CHUNK_SIZE)
                .flatMap(jobCompanyRepository::findAllByCorpNmIn)
                .sortedBy(Company::id)
                .groupByTo(mutableMapOf()) { it.corpNm!! }

        fun resolve(profile: CompanyFetchResult): Company? {
            val corpNm = profile.corpNm?.takeIf(String::isNotBlank)
            val businessNumber = profile.businessNumber?.takeIf(String::isNotBlank)

            val company = when {
                businessNumber != null -> byBusinessNumber[businessNumber]
                    // 사업자번호가 다른 동명 회사를 가져가지 않도록 사업자번호가 없는 회사만 잇는다
                    ?: sameNamedCompany(corpNm, profile.corpAddr) { it.businessNumber == null }
                        ?.apply { this.businessNumber = businessNumber }
                    ?: create(Company(businessNumber = businessNumber, corpNm = corpNm))
                corpNm != null -> sameNamedCompany(corpNm, profile.corpAddr) ?: create(Company(corpNm = corpNm))
                else -> null
            } ?: return null

            businessNumber?.let { byBusinessNumber[it] = company }
            if (corpNm != null && company.corpNm != corpNm) company.corpNm = corpNm
            // 사업자번호 없이 이름으로 이은 프로필은 사업자번호로 확인된 회사 정보를 덮지 않고 빈 칸만 채운다
            val overwrite = businessNumber != null || company.businessNumber == null
            company.reperNm = profile.reperNm.orKeep(company.reperNm, overwrite)
            company.totPsncnt = profile.totPsncnt.orKeep(company.totPsncnt, overwrite)
            company.capitalAmt = profile.capitalAmt.orKeep(company.capitalAmt, overwrite)
            company.yrSalesAmt = profile.yrSalesAmt.orKeep(company.yrSalesAmt, overwrite)
            company.indTpCdNm = profile.indTpCdNm.orKeep(company.indTpCdNm, overwrite)
            company.busiCont = profile.busiCont.orKeep(company.busiCont, overwrite)
            company.corpAddr = profile.corpAddr.orKeep(company.corpAddr, overwrite)
            company.homePg = profile.homePg.orKeep(company.homePg, overwrite)
            company.busiSize = profile.busiSize.orKeep(company.busiSize, overwrite)
            return company
        }

        // 이름이 같은 병원이 지역마다 있다 (예: 중앙병원). 주소를 아는 프로필은 같은 시도이거나 주소를 모르는 회사에만 잇는다
        private fun sameNamedCompany(
            corpNm: String?,
            address: String?,
            eligible: (Company) -> Boolean = { true },
        ): Company? {
            val companies = corpNm?.let(byName::get).orEmpty().filter(eligible)
            val province = Province.of(address) ?: return companies.firstOrNull()
            return companies.firstOrNull { Province.of(it.corpAddr) == province }
                ?: companies.firstOrNull { Province.of(it.corpAddr) == null }
        }

        private fun <T> T?.orKeep(current: T?, overwrite: Boolean): T? =
            if (this != null && (overwrite || current == null)) this else current

        private fun create(company: Company): Company =
            jobCompanyRepository.save(company).also { saved ->
                saved.corpNm?.let { byName.getOrPut(it, ::mutableListOf).add(saved) }
            }
    }

    private data class UpsertResult(val createdIds: List<Long>, val changes: List<JobPostingChange>)

    private sealed interface SnapshotGuard {
        data object Skip : SnapshotGuard
        data object Reconcile : SnapshotGuard
        data class Dropped(val drop: SnapshotDrop) : SnapshotGuard
    }
}

data class JobSyncOutcome(
    val createdIds: List<Long>,
    /** 진행 중인 공고 가운데 마감이나 지원 자격이 바뀐 것 */
    val changes: List<JobPostingChange> = emptyList(),
    val snapshotDrop: SnapshotDrop? = null,
)

data class SnapshotDrop(
    val snapshotSize: Int,
    val missingActiveCount: Long,
    val currentActiveCount: Long,
)
