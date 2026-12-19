package duit.server.domain.volunteer.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.dto.pagination.CursorPageInfo
import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.event.dto.EventResponse
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.volunteer.dto.VolunteerAiResponse
import duit.server.domain.volunteer.dto.VolunteerCursor
import duit.server.domain.volunteer.dto.VolunteerDetailResponse
import duit.server.domain.volunteer.dto.VolunteerFeedParam
import duit.server.domain.volunteer.dto.VolunteerOrganizationDetailResponse
import duit.server.domain.volunteer.dto.VolunteerOrganizationResponse
import duit.server.domain.volunteer.dto.VolunteerOrigin
import duit.server.domain.volunteer.dto.VolunteerSessionResponse
import duit.server.domain.volunteer.dto.VolunteerSort
import duit.server.domain.volunteer.dto.VolunteerSummaryResponse
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.repository.LocatedProgram
import duit.server.domain.volunteer.repository.VolunteerBookmarkRepository
import duit.server.domain.volunteer.repository.VolunteerCenterRepository
import duit.server.domain.volunteer.repository.VolunteerEnrichmentRepository
import duit.server.domain.volunteer.repository.VolunteerOrganizationRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.service.classify.VolunteerText
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 봉사 피드·상세·기관 조회. 우리 DB 만 읽는다 — 요청이 1365·VMS·AI 를 부르지 않는다 (봇이 외부 한도를 쓰지 못한다).
 */
@Service
@Transactional(readOnly = true)
class VolunteerQueryService(
    private val programRepository: VolunteerProgramRepository,
    private val postingRepository: VolunteerPostingRepository,
    private val enrichmentRepository: VolunteerEnrichmentRepository,
    private val organizationRepository: VolunteerOrganizationRepository,
    private val centerRepository: VolunteerCenterRepository,
    private val bookmarkRepository: VolunteerBookmarkRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val securityUtil: SecurityUtil,
    private val eventTypeCatalog: EventTypeCatalog,
) {
    fun getFeed(param: VolunteerFeedParam): CursorPageResponse<VolunteerSummaryResponse> {
        val cursor = param.cursor?.let { VolunteerCursor.decode(it, param.sort) }
        val condition = param.toCondition()
        return when (param.sort) {
            VolunteerSort.DISTANCE -> distanceFeed(param, cursor as VolunteerCursor.Distance?)
            else -> {
                val rows = programRepository.findFeed(condition, param.sort, cursor, param.size + 1)
                val page = rows.take(param.size)
                val next = page.lastOrNull()?.takeIf { rows.size > param.size }?.let { last ->
                    when (param.sort) {
                        VolunteerSort.DEADLINE -> VolunteerCursor.Deadline(last.recruitEndDate, last.id!!)
                        else -> VolunteerCursor.Latest(last.lastPostedAt, last.id!!)
                    }
                }
                pageOf(page.map { it to null }, next)
            }
        }
    }

    /** 반경 안 사각형으로 후보를 DB 에서 거르고, 거리는 메모리에서 계산해 정렬한다 (후보는 id·좌표만 읽는다) */
    private fun distanceFeed(param: VolunteerFeedParam, cursor: VolunteerCursor.Distance?): CursorPageResponse<VolunteerSummaryResponse> {
        val origin = requireNotNull(param.origin())
        val ordered = programRepository.findLocated(param.toCondition(), origin)
            .map { it to distanceMeters(origin, it) }
            .filter { (_, distance) -> distance <= origin.radiusKm * 1000 }
            .sortedWith(compareBy<Pair<LocatedProgram, Long>> { it.second }.thenBy { it.first.id })
            .dropWhile { (located, distance) ->
                cursor != null && (distance < cursor.distanceMeters || (distance == cursor.distanceMeters && located.id <= cursor.id))
            }
            .take(param.size + 1)
        val page = ordered.take(param.size)
        val programs = programRepository.findAllWithOrganizationByIdIn(page.map { it.first.id }).associateBy { it.id!! }
        val next = page.lastOrNull()?.takeIf { ordered.size > param.size }
            ?.let { (located, distance) -> VolunteerCursor.Distance(distance, located.id) }
        return pageOf(page.mapNotNull { (located, distance) -> programs[located.id]?.let { it to distance } }, next)
    }

    private fun pageOf(rows: List<Pair<VolunteerProgram, Long?>>, next: VolunteerCursor?): CursorPageResponse<VolunteerSummaryResponse> {
        val bookmarked = bookmarkedIds(rows.map { it.first.id!! })
        return CursorPageResponse(
            content = rows.map { (program, distance) -> VolunteerSummaryResponse.from(program, program.id in bookmarked, distance) },
            pageInfo = CursorPageInfo(hasNext = next != null, nextCursor = next?.encode(), pageSize = rows.size),
        )
    }

    fun getDetail(programId: Long): VolunteerDetailResponse {
        val program = programRepository.findWithOrganizationById(programId)?.takeUnless { it.hidden }
            ?: throw EntityNotFoundException("봉사를 찾을 수 없습니다: $programId")
        val postings = postingRepository.findAllByProgramIdOrderByRecruitEndDateAscIdAsc(programId)
            .sortedWith(SESSION_ORDER)
        val representative = postings.filter { it.status.isActive }.ifEmpty { postings }
            .sortedWith(compareBy<VolunteerPosting> { !it.hasDetail }.thenBy { it.source != VolunteerSource.V1365 })
            .firstOrNull()
        val enrichment = representative?.contentKey?.let(enrichmentRepository::findByContentKey)
        val event = program.event?.takeIf { it.eventType == EventType.VOLUNTEER && it.status != EventStatus.PENDING }
        return VolunteerDetailResponse(
            summary = VolunteerSummaryResponse.from(program, programId in bookmarkedIds(listOf(programId))),
            address = representative?.address ?: program.address,
            phone = representative?.phone ?: representative?.let(::centerPhone),
            content = representative?.content,
            contentTruncated = representative?.contentTruncated == true,
            requirements = representative?.requirements,
            targetGroup = representative?.targetGroup,
            preTraining = representative?.preTraining,
            minAge = representative?.minAge,
            maxAge = representative?.maxAge,
            gender = representative?.gender,
            ai = enrichment?.let(VolunteerAiResponse::from),
            sessions = postings.map(VolunteerSessionResponse::from),
            event = event?.let { EventResponse.from(it, eventTypeCatalog.snapshotContaining(listOf(it.eventType))) },
        )
    }

    /** 이름 검색. 검색어가 없으면 모집 중인 카드가 많은 기관부터 */
    fun searchOrganizations(keyword: String?, size: Int): List<VolunteerOrganizationResponse> {
        require(size in 1..MAX_ORGANIZATION_PAGE) { "size 는 1~$MAX_ORGANIZATION_PAGE 사이여야 합니다" }
        val trimmed = keyword?.trim()?.takeIf(String::isNotEmpty)
        val organizations = trimmed
            ?.let { organizationRepository.search(it, VolunteerText.organizationKey(it), PageRequest.of(0, size)) }
            ?: organizationRepository.findAllByOpenProgramCountGreaterThanOrderByOpenProgramCountDescIdAsc(0, PageRequest.of(0, size))
        return organizations.map(VolunteerOrganizationResponse::from)
    }

    fun getOrganization(organizationId: Long): VolunteerOrganizationDetailResponse {
        val organization = organizationRepository.findById(organizationId)
            .orElseThrow { EntityNotFoundException("봉사 기관을 찾을 수 없습니다: $organizationId") }
        val programs = programRepository.findByOrganization(organizationId, ORGANIZATION_PROGRAM_LIMIT)
        val bookmarked = bookmarkedIds(programs.map { it.id!! })
        val subscriptionId = securityUtil.getCurrentUserIdOrNull()?.let { userId ->
            subscriptionRepository.findFirstByUserIdAndTypeAndVolunteerOrganizationId(userId, SubscriptionType.VOLUNTEER_ORGANIZATION, organizationId)?.id
        }
        return VolunteerOrganizationDetailResponse(
            organization = VolunteerOrganizationResponse.from(organization),
            subscriptionId = subscriptionId,
            programs = programs.map { VolunteerSummaryResponse.from(it, it.id in bookmarked) },
        )
    }

    private fun bookmarkedIds(programIds: List<Long>): Set<Long> {
        if (programIds.isEmpty()) return emptySet()
        val userId = securityUtil.getCurrentUserIdOrNull() ?: return emptySet()
        return bookmarkRepository.findBookmarkedProgramIds(userId, programIds).toSet()
    }

    /** VMS 는 상세에 연락처를 읽지 않는다 (담당자 개인 연락처). 등록 기관 대표번호를 준다 */
    private fun centerPhone(posting: VolunteerPosting): String? =
        posting.registrantCode?.takeIf { posting.source == VolunteerSource.VMS }
            ?.let { centerRepository.findAllByCenterCodeIn(listOf(it)).firstOrNull()?.phone }

    private fun distanceMeters(origin: VolunteerOrigin, located: LocatedProgram): Long {
        val dLat = Math.toRadians(located.latitude - origin.latitude)
        val dLng = Math.toRadians(located.longitude - origin.longitude)
        val a = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(origin.latitude)) * cos(Math.toRadians(located.latitude)) * sin(dLng / 2).let { it * it }
        return (2 * EARTH_RADIUS_METERS * asin(sqrt(a))).roundToLong()
    }

    companion object {
        private const val EARTH_RADIUS_METERS = 6_371_000.0
        private const val ORGANIZATION_PROGRAM_LIMIT = 50
        const val MAX_ORGANIZATION_PAGE = 50
        private val STATUS_ORDER = listOf(VolunteerStatus.OPEN, VolunteerStatus.UPCOMING, VolunteerStatus.CLOSED)

        /** 모집 중·예정은 마감이 가까운 순, 지난 회차는 최근 순 */
        private val SESSION_ORDER: Comparator<VolunteerPosting> = compareBy<VolunteerPosting> { STATUS_ORDER.indexOf(it.status) }
            .thenComparator { a, b ->
                if (a.status.isActive) compareValues(a.recruitEndDate ?: LocalDate.MAX, b.recruitEndDate ?: LocalDate.MAX)
                else compareValues(b.activityStartDate ?: b.recruitStartDate, a.activityStartDate ?: a.recruitStartDate)
            }
            .thenBy { it.id }
    }
}
