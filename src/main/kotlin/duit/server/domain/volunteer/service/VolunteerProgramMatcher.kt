package duit.server.domain.volunteer.service

import duit.server.domain.event.entity.Event
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerStatus
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import duit.server.domain.volunteer.service.classify.VolunteerText
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

/**
 * 새 공고가 들어갈 카드를 고른다. 호출한 트랜잭션 안에서 쓴다. 앞의 규칙부터 본다.
 *  1. DU-IT 행사 링크가 이 공고를 가리킨다 → 그 행사 카드
 *  2. 같은 출처·같은 등록 기관·같은 제목 키(회차 표현을 지운 제목) → 그 카드 (같은 봉사의 회차)
 *  3. 다른 출처에 같은 제목 키로 올라온 공고 → 기관이 같고 날짜가 [CLOSE_DAYS] 일 안이면 그 카드
 *     (기관 이름이 달라도 시군구가 같고 날짜가 가깝고 제목이 충분히 길면 같은 공고로 본다)
 *  4. 같은 제목 키의 DU-IT 행사 → 기관이 같거나 날짜가 가까우면 그 카드
 *  5. 없으면 새 카드
 * 애매하면 묶지 않는다 — 따로 보이는 것이 잘못 합쳐 지원 링크를 잃는 것보다 낫다. 고칠 때는 관리자 API 로 합친다.
 */
@Component
class VolunteerProgramMatcher(
    private val postingRepository: VolunteerPostingRepository,
    private val programRepository: VolunteerProgramRepository,
    private val organizations: VolunteerOrganizations,
) {
    /** @return 출처 ID → 카드 (새 카드는 저장해서 준다) */
    fun assign(listings: List<VolunteerListing>, now: LocalDateTime): Map<String, VolunteerProgram> {
        if (listings.isEmpty()) return emptyMap()
        val source = listings.first().source
        val keys = listings.associate { it.sourceId to Keys.of(it) }

        val seriesProgramIds = keys.values.map { it.series }.distinct().chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(postingRepository::findLatestProgramIdsBySeriesKeys)
            .associate { it.seriesKey to it.programId }
        val seriesPrograms = programRepository.findAllById(seriesProgramIds.values.distinct()).associateBy { it.id!! }
        val crossSource = keys.values.map { it.title }.distinct().chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { postingRepository.findAllByTitleKeyInAndSourceNot(it, source) }
            .groupBy { it.titleKey }
        val eventPrograms = programRepository.findAllWithEvent()
        val eventByLink = eventPrograms.mapNotNull { program -> VolunteerLinks.postingOf(program.event!!.uri)?.let { it to program } }.toMap()
        val eventByTitle = eventPrograms.groupBy { VolunteerText.titleKey(it.event!!.title) }

        val organizationOf = organizations.resolver(listings.map { it.organizationName })
        val assigned = mutableMapOf<String, VolunteerProgram>()
        return listings.associate { listing ->
            val key = keys.getValue(listing.sourceId)
            val program = eventByLink[listing.source to listing.sourceId]
                ?: assigned[key.series]
                ?: seriesProgramIds[key.series]?.let(seriesPrograms::get)
                ?: crossSourceMatch(listing, key, crossSource[key.title].orEmpty())
                ?: eventMatch(listing, eventByTitle[key.title].orEmpty())
                ?: create(listing, organizationOf(listing.organizationName), now)
            assigned[key.series] = program
            listing.sourceId to program
        }
    }

    /** 새 DU-IT 행사와 같은 봉사인 공고의 카드 (행사가 아직 없는 카드만) */
    fun programForEvent(event: Event): VolunteerProgram? {
        VolunteerLinks.postingOf(event.uri)
            ?.let { (source, id) -> postingRepository.findBySourceAndSourceId(source, id) }
            ?.program?.takeIf { it.event == null }
            ?.let { return it }
        val host = event.hosts.firstOrNull()?.name.orEmpty()
        val eventDate = event.startAt?.toLocalDate() ?: event.recruitmentStartAt?.toLocalDate()
        return postingRepository.findAllByTitleKeyIn(listOf(VolunteerText.titleKey(event.title)))
            .filter { it.program.event == null }
            .filter { posting ->
                val sameOrganization = host.isNotBlank() &&
                    (VolunteerText.sameOrganization(host, posting.organizationName) ||
                        posting.registrantName?.let { VolunteerText.sameOrganization(host, it) } == true)
                sameOrganization && close(eventDate, posting.activityStartDate ?: posting.recruitStartDate) != false
            }
            .sortedWith(compareBy<VolunteerPosting> { it.status == VolunteerStatus.CLOSED }.thenByDescending { it.id })
            .firstOrNull()?.program
    }

    private fun crossSourceMatch(listing: VolunteerListing, key: Keys, candidates: List<VolunteerPosting>): VolunteerProgram? =
        candidates.firstOrNull { candidate ->
            val dates = close(key.date, candidate.activityStartDate ?: candidate.recruitStartDate)
            val sameOrganization = VolunteerText.sameOrganization(listing.organizationName, candidate.organizationName) ||
                listOfNotNull(candidate.registrantName).any { VolunteerText.sameOrganization(listing.organizationName, it) }
            val samePlace = listing.region != null && listing.region == candidate.region &&
                listing.sigungu != null && listing.sigungu == candidate.sigungu
            (sameOrganization && dates != false) || (samePlace && dates == true && key.title.length >= SPECIFIC_TITLE_LENGTH)
        }?.program

    private fun eventMatch(listing: VolunteerListing, candidates: List<VolunteerProgram>): VolunteerProgram? =
        candidates.firstOrNull { program ->
            val event = program.event!!
            val sameOrganization = event.hosts.any { VolunteerText.sameOrganization(it.name, listing.organizationName) }
            val dates = close(Keys.of(listing).date, event.startAt?.toLocalDate())
            (sameOrganization && dates != false) || dates == true
        }

    private fun create(listing: VolunteerListing, organization: VolunteerOrganization, now: LocalDateTime): VolunteerProgram =
        programRepository.save(
            VolunteerProgram(
                organization = organization,
                title = listing.title.take(VolunteerPosting.TITLE_LENGTH),
                category = VolunteerCategory.OTHER,
                status = if (listing.open) VolunteerStatus.OPEN else VolunteerStatus.CLOSED,
                firstPostedAt = now,
                lastPostedAt = now,
            )
        )

    /** 두 날짜가 [CLOSE_DAYS] 일 안이다. 한쪽이라도 모르면 null */
    private fun close(a: LocalDate?, b: LocalDate?): Boolean? =
        if (a == null || b == null) null else abs(a.toEpochDay() - b.toEpochDay()) <= CLOSE_DAYS

    data class Keys(val series: String, val title: String, val date: LocalDate?) {
        companion object {
            fun of(listing: VolunteerListing) = Keys(
                series = VolunteerText.seriesKey(listing.source, listing.registrantName ?: listing.organizationName, listing.title),
                title = VolunteerText.titleKey(listing.title),
                date = listing.activityStartDate ?: listing.recruitStartDate,
            )
        }
    }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private const val CLOSE_DAYS = 45L
        private const val SPECIFIC_TITLE_LENGTH = 8
    }
}
