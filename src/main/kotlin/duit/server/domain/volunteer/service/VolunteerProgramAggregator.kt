package duit.server.domain.volunteer.service

import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.eventtype.entity.EventType
import duit.server.domain.volunteer.entity.TimeSlot
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerEnrichment
import duit.server.domain.volunteer.entity.VolunteerLocationPrecision
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerProgramFacts
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.entity.VolunteerTraits
import duit.server.domain.volunteer.entity.Weekdays
import duit.server.domain.volunteer.repository.VolunteerEnrichmentRepository
import duit.server.domain.volunteer.repository.VolunteerOrganizationRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.service.classify.VolunteerClassificationInput
import duit.server.domain.volunteer.service.classify.VolunteerClassifier
import duit.server.domain.volunteer.service.classify.VolunteerText
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 카드에 묶인 공고·행사로 카드의 피드 값을 다시 계산한다 ([VolunteerProgram.refresh]). 호출한 트랜잭션 안에서 쓴다.
 *
 * - 상태: 모집 중인 회차가 하나라도 있으면 모집 중, 없고 예정이 있으면 예정, 아니면 마감.
 * - 마감일·모집 시작일: 그 상태의 회차 중 가장 가까운 것. 마감 카드는 마지막 마감일.
 * - 대표 공고(제목, 기관, 장소, 인원, 요약): DU-IT 행사 > 상세를 읽은 공고 > 1365 > VMS, 그중 마감이 가까운 것.
 * - 자격 표시: 회차마다 규칙 분류에 AI 판단을 덮어 합친다 ([VolunteerTraits.combine]).
 */
@Component
class VolunteerProgramAggregator(
    private val programRepository: VolunteerProgramRepository,
    private val postingRepository: VolunteerPostingRepository,
    private val enrichmentRepository: VolunteerEnrichmentRepository,
    private val organizationRepository: VolunteerOrganizationRepository,
    private val organizations: VolunteerOrganizations,
    private val districts: VolunteerDistricts,
) {
    /** [programIds] 카드를 다시 계산하고, 바뀐 기관의 카드 수를 다시 센다 */
    fun refresh(programIds: Collection<Long>, now: LocalDateTime = LocalDateTime.now()) {
        if (programIds.isEmpty()) return
        programIds.distinct().chunked(CHUNK_SIZE).forEach { ids ->
            val programs = programRepository.findAllWithOrganizationByIdIn(ids)
            val postingsByProgram = postingRepository.findAllByProgramIdIn(ids).groupBy { it.program.id!! }
            val enrichments = postingsByProgram.values.flatten().mapNotNull { it.contentKey }.distinct()
                .chunked(CHUNK_SIZE)
                .flatMap(enrichmentRepository::findAllByContentKeyIn)
                .associateBy { it.contentKey }
            val organizationNames = programs.associate { program ->
                program.id!! to organizationName(program, postingsByProgram[program.id].orEmpty())
            }
            val organizationsByKey = organizations.resolve(organizationNames.values.filterNotNull())
            val organizationIds = programs.mapTo(mutableSetOf()) { it.organization.id!! }
            programs.forEach { program ->
                val organization = organizationNames[program.id]?.let { organizationsByKey[VolunteerText.organizationKey(it)] }
                    ?: program.organization
                val facts = facts(program, postingsByProgram[program.id].orEmpty(), enrichments, organization, now)
                program.refresh(facts, now)
                program.organization.locate(program.region, program.sigungu)
                organizationIds += program.organization.id!!
            }
            organizationRepository.refreshCounts(organizationIds)
        }
    }

    /** 카드의 기관: DU-IT 행사의 첫 주최 기관, 없으면 대표 공고의 기관 */
    private fun organizationName(program: VolunteerProgram, postings: List<VolunteerPosting>): String? =
        volunteerEvent(program)?.hosts?.firstOrNull()?.name
            ?: representative(postings.filter { it.status.isActive }.ifEmpty { postings })?.organizationName

    private fun volunteerEvent(program: VolunteerProgram): Event? =
        program.event?.takeIf { it.eventType == EventType.VOLUNTEER && it.status != EventStatus.PENDING }

    internal fun facts(
        program: VolunteerProgram,
        postings: List<VolunteerPosting>,
        enrichments: Map<String, VolunteerEnrichment>,
        organization: VolunteerOrganization,
        now: LocalDateTime,
    ): VolunteerProgramFacts {
        val event = volunteerEvent(program)
        val eventSchedule = event?.let { EventSchedule.of(it, now) }
        val active = postings.filter { it.status.isActive }
        val scope = active.ifEmpty { postings }
        val representative = representative(scope)

        val statuses = active.map { it.status } + listOfNotNull(eventSchedule?.status)
        val status = when {
            VolunteerStatus.OPEN in statuses -> VolunteerStatus.OPEN
            VolunteerStatus.UPCOMING in statuses -> VolunteerStatus.UPCOMING
            else -> VolunteerStatus.CLOSED
        }
        val deadlines = if (status.isActive) {
            active.filter { it.status == status }.map { it.recruitStartDate to it.recruitEndDate } +
                listOfNotNull(eventSchedule?.takeIf { it.status == status }?.let { it.recruitStart to it.recruitEnd })
        } else {
            postings.map { it.recruitStartDate to it.recruitEndDate } +
                listOfNotNull(eventSchedule?.let { it.recruitStart to it.recruitEnd })
        }
        val recruitEnd = deadlines.mapNotNull { it.second }.let { if (status.isActive) it.minOrNull() else it.maxOrNull() }
        val recruitStart = deadlines.mapNotNull { it.first }.let { if (status.isActive) it.minOrNull() else it.maxOrNull() }

        val activityStarts = scope.mapNotNull { it.activityStartDate } + listOfNotNull(eventSchedule?.activityStart)
        val activityEnds = scope.mapNotNull { it.activityEndDate ?: it.activityStartDate } + listOfNotNull(eventSchedule?.activityEnd)

        val postedAts = postings.map { it.postedAt } + listOfNotNull(event?.createdAt)
        val eventClassification = event?.let { classify(it) }
        val traits = VolunteerTraits.combine(
            scope.map { posting -> posting.contentKey?.let(enrichments::get)?.overlay(posting.traits) ?: posting.traits } +
                listOfNotNull(eventClassification?.traits)
        )
        val category = (scope.map { it.category } + listOfNotNull(eventClassification?.category)).minOrNull()
            ?: VolunteerCategory.OTHER

        val located = scope.firstOrNull { it.latitude != null && it.longitude != null && it.id == representative?.id }
            ?: scope.firstOrNull { it.latitude != null && it.longitude != null }
        val region = representative?.region ?: located?.region ?: organization.region
        val sigungu = representative?.sigungu ?: located?.sigungu ?: organization.sigungu.takeIf { region == organization.region }
        val centroid = if (located == null) districts.centroid(region, sigungu) else null

        return VolunteerProgramFacts(
            organization = organization,
            title = event?.title ?: representative?.title ?: program.title,
            category = category,
            status = status,
            region = region,
            sigungu = sigungu,
            place = representative?.place ?: located?.place,
            address = representative?.address ?: located?.address,
            latitude = located?.latitude ?: centroid?.first,
            longitude = located?.longitude ?: centroid?.second,
            locationPrecision = when {
                located != null -> VolunteerLocationPrecision.EXACT
                centroid != null -> VolunteerLocationPrecision.DISTRICT
                else -> null
            },
            recruitStartDate = recruitStart,
            recruitEndDate = recruitEnd,
            activityStartDate = activityStarts.minOrNull(),
            activityEndDate = activityEnds.maxOrNull(),
            weekdays = Weekdays.union(
                scope.map { it.weekdays ?: Weekdays.ofPeriod(it.activityStartDate, it.activityEndDate) } +
                    (eventSchedule?.let { listOf(Weekdays.ofPeriod(it.activityStart, it.activityEnd)) } ?: emptyList())
            ),
            timeSlots = timeSlots(scope, event),
            online = scope.isNotEmpty() && scope.all { it.online },
            traits = traits,
            recruitCount = representative?.recruitCount,
            appliedCount = representative?.appliedCount,
            openPostingCount = active.size,
            sourceMask = postings.fold(if (event != null) VolunteerSource.DUIT.bit else 0) { mask, posting -> mask or posting.source.bit },
            summary = representative?.contentKey?.let(enrichments::get)?.summary,
            thumbnail = event?.thumbnail,
            firstPostedAt = postedAts.minOrNull() ?: program.firstPostedAt,
            lastPostedAt = postedAts.maxOrNull() ?: program.lastPostedAt,
        )
    }

    /** 상세를 읽은 공고 > 1365 > VMS, 그다음 모집 중 > 예정, 마감이 가까운 순 */
    private fun representative(postings: List<VolunteerPosting>): VolunteerPosting? = postings.minWithOrNull(
        compareBy<VolunteerPosting> { !it.hasDetail }
            .thenBy { SOURCE_PRIORITY.indexOf(it.source) }
            .thenBy { STATUS_PRIORITY.indexOf(it.status) }
            .thenBy(nullsLast()) { it.recruitEndDate }
            .thenBy { it.id ?: Long.MAX_VALUE }
    )

    /** 회차들의 활동 시간대. 시간을 아는 회차만 합친다 ([Weekdays.union] 과 같은 이유). 아는 회차가 없으면 DU-IT 행사 시각 */
    private fun timeSlots(scope: List<VolunteerPosting>, event: Event?): String? {
        val known = scope.mapNotNull { posting -> posting.activityStartTime?.let { it to posting.activityEndTime } }
        if (known.isNotEmpty()) return TimeSlot.mask(known.flatMapTo(mutableSetOf()) { (start, end) -> TimeSlot.overlapping(start, end) })
        val start = event?.startAt ?: return null
        val end = event.endAt?.takeIf { it.toLocalDate() == start.toLocalDate() }?.toLocalTime()
        return TimeSlot.mask(TimeSlot.overlapping(start.toLocalTime(), end))
    }

    private fun classify(event: Event) = VolunteerClassifier.classify(
        VolunteerClassificationInput(title = event.title, organizationName = event.hosts.joinToString(" ") { it.name })
    )

    /** DU-IT 행사의 모집 상태와 날짜 */
    private data class EventSchedule(
        val status: VolunteerStatus,
        val recruitStart: LocalDate?,
        val recruitEnd: LocalDate?,
        val activityStart: LocalDate?,
        val activityEnd: LocalDate?,
    ) {
        companion object {
            /**
             * 모집 기간이 있으면 그 기간으로, 없으면 행사가 끝날 때까지 지원할 수 있다고 본다
             * (DU-IT 봉사 행사는 대부분 모집 기간 없이 "행사일까지" 받는다).
             */
            fun of(event: Event, now: LocalDateTime): EventSchedule {
                val recruitEnd = event.recruitmentEndAt
                val activityEnd = event.endAt ?: event.startAt
                val status = when (event.status) {
                    EventStatus.RECRUITMENT_WAITING -> VolunteerStatus.UPCOMING
                    EventStatus.RECRUITING -> VolunteerStatus.OPEN
                    EventStatus.EVENT_WAITING, EventStatus.ACTIVE ->
                        if (recruitEnd == null && (activityEnd == null || activityEnd >= now)) VolunteerStatus.OPEN else VolunteerStatus.CLOSED
                    EventStatus.FINISHED, EventStatus.PENDING -> VolunteerStatus.CLOSED
                }
                val deadline = recruitEnd ?: event.startAt?.takeIf { it >= now } ?: activityEnd
                return EventSchedule(
                    status = status,
                    recruitStart = event.recruitmentStartAt?.toLocalDate(),
                    recruitEnd = deadline?.toLocalDate(),
                    activityStart = event.startAt?.toLocalDate(),
                    activityEnd = activityEnd?.toLocalDate(),
                )
            }
        }
    }

    companion object {
        private const val CHUNK_SIZE = 500
        private val SOURCE_PRIORITY = listOf(VolunteerSource.V1365, VolunteerSource.VMS)
        private val STATUS_PRIORITY = listOf(VolunteerStatus.OPEN, VolunteerStatus.UPCOMING, VolunteerStatus.CLOSED)
    }
}
