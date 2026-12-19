package duit.server.domain.volunteer.service

import duit.server.domain.common.quota.ExternalApi
import duit.server.domain.common.quota.ExternalApiQuota
import duit.server.domain.volunteer.dto.admin.ExternalApiUsageResponse
import duit.server.domain.volunteer.dto.admin.VolunteerAdminProgramResponse
import duit.server.domain.volunteer.dto.admin.VolunteerSyncStatusResponse
import duit.server.domain.volunteer.dto.admin.VolunteerSyncTaskStatus
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import duit.server.domain.volunteer.repository.VolunteerBookmarkRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.service.classify.VolunteerText
import jakarta.annotation.PreDestroy
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 봉사 피드 운영: 수집 상태, 수동 실행, 카드 숨김·분류 고정, 잘못 묶인 카드 고치기, 서퍼의 중복 확인.
 */
@Service
@Transactional(readOnly = true)
class VolunteerAdminService(
    private val programRepository: VolunteerProgramRepository,
    private val postingRepository: VolunteerPostingRepository,
    private val bookmarkRepository: VolunteerBookmarkRepository,
    private val organizations: VolunteerOrganizations,
    private val aggregator: VolunteerProgramAggregator,
    private val states: VolunteerSyncStates,
    private val quota: ExternalApiQuota,
    private val syncService: VolunteerSyncService,
    private val entityManager: EntityManager,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 수동 실행은 오래 걸려(상세 읽기 10분) 요청을 기다리게 하지 않는다. 한 번에 하나씩 */
    private val manualRuns: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "volunteer-manual-sync").apply { isDaemon = true } }

    fun syncStatus(today: LocalDate = LocalDate.now()): VolunteerSyncStatusResponse {
        val taskStates = states.all()
        val usage = quota.usageOn(today)
        val now = LocalDateTime.now()
        return VolunteerSyncStatusResponse(
            tasks = VolunteerSyncTask.entries.map { VolunteerSyncTaskStatus.of(it, it.interval, taskStates[it]) },
            quotas = ExternalApi.entries.map { api ->
                ExternalApiUsageResponse(
                    api = api,
                    date = today,
                    callCount = usage[api]?.callCount ?: 0,
                    budget = api.budget,
                    dailyLimit = api.dailyLimit,
                    blockedUntil = usage[api]?.blockedUntil,
                )
            },
            activePostings = EXTERNAL_SOURCES.associateWith { postingRepository.countBySourceAndStatusNot(it, VolunteerStatus.CLOSED) },
            listedPrograms = programRepository.countByListedTrue(),
            pendingDetails = EXTERNAL_SOURCES.associateWith { postingRepository.findDueDetails(it, now).size },
        )
    }

    /** 작업을 바로 돌린다 (뒤에서). 다른 실행이 돌고 있으면 그 실행이 끝난 뒤 임대를 못 잡아 건너뛸 수 있다 */
    fun runNow(task: VolunteerSyncTask) {
        manualRuns.execute {
            runCatching { syncService.runNow(task) }
                .onSuccess { ran -> if (!ran) log.info("봉사 수집 {} 수동 실행: 다른 실행이 돌고 있어 건너뜀", task) }
                .onFailure { log.error("봉사 수집 {} 수동 실행 실패", task, it) }
        }
    }

    @Transactional
    fun hide(programId: Long, hidden: Boolean): VolunteerAdminProgramResponse {
        val program = program(programId).apply { hide(hidden) }
        organizations.refreshCounts(listOf(program.organization.id!!))
        return VolunteerAdminProgramResponse.from(program)
    }

    /** 분류를 고정한다. null 이면 고정을 풀고 다시 계산한다 */
    @Transactional
    fun overrideCategory(programId: Long, category: VolunteerCategory?): VolunteerAdminProgramResponse {
        val program = program(programId)
        program.overrideCategory(category, program.category)
        aggregator.refresh(listOf(programId))
        return VolunteerAdminProgramResponse.from(program)
    }

    /**
     * [sourceId] 카드를 [targetId] 카드에 합친다 (중복을 못 찾은 경우). 공고·DU-IT 행사·북마크를 옮기고 빈 카드는 지운다.
     * 지운 카드를 가리키던 알람은 함께 지워진다.
     */
    @Transactional
    fun merge(sourceId: Long, targetId: Long): VolunteerAdminProgramResponse {
        require(sourceId != targetId) { "같은 카드끼리는 합칠 수 없습니다" }
        val source = program(sourceId)
        val target = program(targetId)
        check(source.event == null || target.event == null) { "두 카드 모두 DU-IT 행사가 있어 합칠 수 없습니다" }

        val sourceOrganizationId = source.organization.id!!
        source.event?.let { event ->
            source.detachEvent()
            entityManager.flush()
            target.attachEvent(event)
        }
        postingRepository.findAllByProgramIdIn(listOf(sourceId)).forEach { it.moveTo(target) }
        entityManager.flush()

        // 아래 일괄 수정은 영속성 컨텍스트를 비운다 — 이 뒤로는 카드를 다시 읽는다
        bookmarkRepository.deleteAllByIdInBatch(bookmarkRepository.findOverlappingIds(sourceId, targetId))
        bookmarkRepository.moveAll(source, target)
        programRepository.deleteById(sourceId)
        entityManager.flush()

        aggregator.refresh(listOf(targetId))
        val merged = program(targetId)
        organizations.refreshCounts(listOf(merged.organization.id!!, sourceOrganizationId))
        return VolunteerAdminProgramResponse.from(merged)
    }

    /** 공고 한 건을 새 카드로 떼어 낸다 (잘못 묶인 경우). 같은 회차 키의 다음 공고는 새 카드로 간다 */
    @Transactional
    fun detachPosting(postingId: Long): VolunteerAdminProgramResponse {
        val posting = postingRepository.findById(postingId).orElseThrow { EntityNotFoundException("봉사 공고를 찾을 수 없습니다: $postingId") }
        val previous = posting.program
        val siblings = postingRepository.findAllByProgramIdOrderByRecruitEndDateAscIdAsc(previous.id!!)
        check(siblings.size > 1 || previous.event != null) { "카드에 이 공고 하나뿐입니다" }
        val detached = programRepository.save(
            VolunteerProgram(
                organization = organizations.resolve(posting.organizationName),
                title = posting.title,
                category = posting.category,
                status = posting.status,
                firstPostedAt = posting.postedAt,
                lastPostedAt = posting.postedAt,
            )
        )
        posting.moveTo(detached)
        aggregator.refresh(listOf(previous.id!!, detached.id!!))
        return VolunteerAdminProgramResponse.from(detached)
    }

    /**
     * 서퍼가 봉사 행사를 올리기 전에 이미 피드에 있는지 본다. 있어도 행사를 올려도 된다 — 다음 수집이 같은 카드에 묶는다.
     *  - url 이 1365·VMS 공고면 그 공고의 카드
     *  - 제목이 같은(회차 표현을 지운 제목) 공고의 카드. hostName 을 주면 기관이 같은 것만
     */
    fun findMatches(url: String?, title: String?, hostName: String?): List<VolunteerAdminProgramResponse> {
        require(!url.isNullOrBlank() || !title.isNullOrBlank()) { "url 이나 title 이 필요합니다" }
        val byUrl = VolunteerLinks.postingOf(url)
            ?.let { (source, id) -> postingRepository.findBySourceAndSourceId(source, id) }
            ?.let { listOf(it.program.id!! to MATCHED_BY_URL) }
            .orEmpty()
        val byTitle = title?.takeIf(String::isNotBlank)
            ?.let { postingRepository.findAllByTitleKeyIn(listOf(VolunteerText.titleKey(it))) }
            .orEmpty()
            .filter { posting ->
                hostName.isNullOrBlank() || VolunteerText.sameOrganization(hostName, posting.organizationName) ||
                    posting.registrantName?.let { VolunteerText.sameOrganization(hostName, it) } == true
            }
            .map { it.program.id!! to MATCHED_BY_TITLE }
        val matches = (byUrl + byTitle).distinctBy { it.first }.take(MAX_MATCHES)
        val programs = programRepository.findAllWithOrganizationByIdIn(matches.map { it.first }).associateBy { it.id!! }
        return matches.mapNotNull { (id, matchedBy) -> programs[id]?.let { VolunteerAdminProgramResponse.from(it, matchedBy) } }
    }

    private fun program(programId: Long): VolunteerProgram =
        programRepository.findWithOrganizationById(programId) ?: throw EntityNotFoundException("봉사를 찾을 수 없습니다: $programId")


    @PreDestroy
    fun shutdown() {
        manualRuns.shutdownNow()
    }

    companion object {
        private val EXTERNAL_SOURCES = listOf(VolunteerSource.V1365, VolunteerSource.VMS)
        private const val MATCHED_BY_URL = "URL"
        private const val MATCHED_BY_TITLE = "TITLE"
        private const val MAX_MATCHES = 20
    }
}
