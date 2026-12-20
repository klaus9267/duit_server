package duit.server.domain.volunteer.service

import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerOrganization
import duit.server.domain.volunteer.entity.VolunteerPosting
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.entity.VolunteerSource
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
 *  3. 다른 출처에 같은 제목 키로 올라온 공고 → 같은 곳이면 그 카드 ([sameProgram])
 *     - 기관이 같고(다른 지점 번호가 아니고) 지역이 어긋나지 않고 날짜가 [CLOSE_DAYS] 일 안이다
 *     - 기관 이름이 달라도 도로명 주소(도로명 + 건물번호)와 지역이 같고 날짜가 가깝다
 *     VMS 목록의 지역(areaName)은 실제 장소와 자주 다르다 (2026-12 운영: 같은 복지관이 다른 시도로 나온다). 그래서 VMS 지역은
 *     상세를 읽은 뒤에만 쓴다. 목록만으로 못 찾은 짝은 상세를 처음 읽은 뒤 다시 찾는다 ([crossSourceProgramFor]).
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

    /**
     * 상세를 처음 읽어 지역·주소·날짜를 알게 된 공고가 다른 출처에 올라온 같은 공고의 카드와 합쳐져야 하면 그 카드.
     * 공고의 카드가 이 출처 공고만으로 된 자동 카드일 때만 본다 (DU-IT 행사·다른 출처가 붙었거나, 관리자가 숨기거나 분류를 고정한 카드는 그대로 둔다).
     */
    fun crossSourceProgramFor(posting: VolunteerPosting): VolunteerProgram? {
        val program = posting.program
        if (!program.automatic) return null
        if (postingRepository.findAllByProgramIdIn(listOf(program.id!!)).any { it.source != posting.source }) return null
        val subject = Subject.of(posting)
        return postingRepository.findAllByTitleKeyInAndSourceNot(listOf(posting.titleKey), posting.source)
            .filter { it.program.id != program.id }
            .sortedWith(compareBy<VolunteerPosting> { it.status == VolunteerStatus.CLOSED }.thenBy { it.id })
            .firstOrNull { sameProgram(subject, Subject.of(it)) }
            ?.program
    }

    /**
     * 상세를 처음 읽은 공고가 목록만 보고 다른 출처 공고와 묶였는데, 이 공고의 회차(같은 출처·같은 회차 키) 중 어느 것도
     * 그 다른 출처 공고와 같은 곳이 아니면 떼어 낼 회차 공고들 (VMS 목록 지역을 모를 때 이름만 닮은 다른 지점과 묶인 것).
     * 관리자가 손댄 카드는 그대로 둔다.
     */
    fun misplacedPostings(posting: VolunteerPosting): List<VolunteerPosting> {
        val program = posting.program
        if (!program.automatic) return emptyList()
        val siblings = postingRepository.findAllByProgramIdIn(listOf(program.id!!))
        val others = siblings.filter { it.source != posting.source }.map(Subject::of)
        val series = siblings.filter { it.source == posting.source && it.seriesKey == posting.seriesKey }
        val belongs = series.any { mine -> Subject.of(mine).let { subject -> others.any { sameProgram(subject, it) } } }
        return if (others.isEmpty() || belongs) emptyList() else series
    }

    private fun crossSourceMatch(listing: VolunteerListing, key: Keys, candidates: List<VolunteerPosting>): VolunteerProgram? {
        val subject = Subject.of(listing, key.date)
        return candidates.firstOrNull { sameProgram(subject, Subject.of(it)) }?.program
    }

    private fun sameProgram(a: Subject, b: Subject): Boolean {
        val dates = close(a.date, b.date)
        val sameOrganization = a.organizations.any { x -> b.organizations.any { y -> VolunteerText.sameOrganization(x, y) } } &&
            !VolunteerText.differentBranch(a.organizations, b.organizations) &&
            (a.region == null || b.region == null || a.region == b.region)
        val sameAddress = a.addressKey != null && a.addressKey == b.addressKey && a.region != null && a.region == b.region &&
            (a.sigungu == null || b.sigungu == null || a.sigungu == b.sigungu)
        return (sameOrganization && dates != false) || (sameAddress && dates == true)
    }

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
    /** 관리자가 손대지 않은 카드 (DU-IT 행사가 없고, 숨기거나 분류를 고정하지 않았다) */
    private val VolunteerProgram.automatic: Boolean
        get() = event == null && !hidden && categoryOverride == null

    private fun close(a: LocalDate?, b: LocalDate?): Boolean? =
        if (a == null || b == null) null else abs(a.toEpochDay() - b.toEpochDay()) <= CLOSE_DAYS

    /** 다른 출처의 공고와 같은 봉사인지 견줄 값. 지역·시군구는 믿을 수 있을 때만 (1365, 또는 상세를 읽은 VMS) */
    private data class Subject(
        val organizations: List<String>,
        val region: WorkRegion?,
        val sigungu: String?,
        val addressKey: String?,
        val date: LocalDate?,
    ) {
        companion object {
            fun of(listing: VolunteerListing, date: LocalDate?): Subject {
                val placeKnown = listing.source != VolunteerSource.VMS
                return Subject(
                    organizations = listOfNotNull(listing.organizationName, listing.registrantName).distinct(),
                    region = listing.region.takeIf { placeKnown },
                    sigungu = listing.sigungu.takeIf { placeKnown },
                    addressKey = VolunteerText.addressKey(listing.address) ?: VolunteerText.addressKey(listing.place),
                    date = date,
                )
            }

            fun of(posting: VolunteerPosting): Subject {
                val placeKnown = posting.source != VolunteerSource.VMS || posting.hasDetail
                return Subject(
                    organizations = listOfNotNull(posting.organizationName, posting.registrantName).distinct(),
                    region = posting.region.takeIf { placeKnown },
                    sigungu = posting.sigungu.takeIf { placeKnown },
                    addressKey = VolunteerText.addressKey(posting.address) ?: VolunteerText.addressKey(posting.place),
                    date = posting.activityStartDate ?: posting.recruitStartDate,
                )
            }
        }
    }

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
    }
}
