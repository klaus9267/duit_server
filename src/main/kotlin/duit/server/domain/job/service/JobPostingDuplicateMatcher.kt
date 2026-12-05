package duit.server.domain.job.service

import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * 다른 출처에 같은 공고가 올라왔는지 판정한다. 셋을 모두 만족해야 같은 공고로 본다.
 * 1. 기간: 마감일이 같다. 원본에 마감일이 없으면(채용시까지·상시) 등록일 차이가 [OPEN_ENDED_POSTED_DAYS]일 이내
 * 2. 기관: 기관명이 같거나, 한쪽 기관명(4자 이상)이 다른 쪽 기관명·제목에 들어 있다 (예: 대한적십자사 ↔ 인천사할린동포복지회관)
 * 3. 제목: 글자 2-gram Dice 유사도가 [MIN_TITLE_SIMILARITY] 이상
 *
 * 기준값은 2026-11-15 운영 데이터로 정했다. 실제 중복 1쌍의 유사도는 0.59, 기관만 같은 다른 공고는 최대 0.35,
 * 마감일만 같은 다른 공고는 최대 0.37 이었다.
 */
object JobPostingDuplicateMatcher {

    const val MIN_TITLE_SIMILARITY = 0.4
    const val OPEN_ENDED_POSTED_DAYS = 3L
    private const val MIN_CONTAINED_NAME_LENGTH = 4

    private val legalEntityMarks = Regex("""\((?:재|주|사|의|학)\)|㈜|주식회사|재단법인|사단법인|의료법인|학교법인|사회복지법인""")
    private val nonWordChars = Regex("""[^0-9A-Za-z가-힣]""")

    /** [originals] 중 [candidate] 와 같은 공고. 여럿이면 제목이 가장 비슷한 공고, 같으면 먼저 등록된(id 가 작은) 공고 */
    fun findOriginal(
        candidate: JobPostingDuplicateCandidate,
        originals: Collection<JobPostingDuplicateCandidate>,
    ): JobPostingDuplicateCandidate? {
        val candidateBigrams = bigrams(candidate.title)
        return originals.asSequence()
            .filter { isSamePeriod(candidate, it) && isSameOrganization(candidate, it) }
            .map { it to dice(candidateBigrams, bigrams(it.title)) }
            .filter { (_, similarity) -> similarity >= MIN_TITLE_SIMILARITY }
            .maxWithOrNull(compareBy<Pair<JobPostingDuplicateCandidate, Double>> { it.second }.thenByDescending { it.first.id })
            ?.first
    }

    private fun isSamePeriod(candidate: JobPostingDuplicateCandidate, original: JobPostingDuplicateCandidate): Boolean =
        original.expiresAt
            ?.let { it.toLocalDate() == candidate.expiresAt?.toLocalDate() }
            ?: (abs(ChronoUnit.DAYS.between(candidate.postedAt.toLocalDate(), original.postedAt.toLocalDate())) <= OPEN_ENDED_POSTED_DAYS)

    private fun isSameOrganization(candidate: JobPostingDuplicateCandidate, original: JobPostingDuplicateCandidate): Boolean {
        val candidateName = normalize(candidate.companyName)
        val originalName = normalize(original.companyName)
        return (candidateName.isNotEmpty() && candidateName == originalName) ||
            originalName.isContainedIn(candidateName + normalize(candidate.title)) ||
            candidateName.isContainedIn(originalName + normalize(original.title))
    }

    private fun String.isContainedIn(text: String): Boolean =
        length >= MIN_CONTAINED_NAME_LENGTH && text.contains(this)

    private fun bigrams(text: String?): Set<String> =
        normalize(text).windowed(2).toSet()

    private fun dice(a: Set<String>, b: Set<String>): Double =
        if (a.isEmpty() || b.isEmpty()) 0.0
        else 2.0 * a.count(b::contains) / (a.size + b.size)

    private fun normalize(text: String?): String =
        text.orEmpty().replace(legalEntityMarks, "").replace(nonWordChars, "")
}
