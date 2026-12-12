package duit.server.domain.subscription.service.matcher

import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import org.springframework.stereotype.Component

/**
 * 채용공고 수집 시 매칭되는 구독을 찾는다. 한 번 수집한 공고를 모아 구독 조회를 한 번씩만 한다.
 *  - JOB_COMPANY: 공고의 회사를 구독
 *  - JOB_KEYWORD: 제목·회사명·모집직종·근무지역·검색 키워드에서 [KeywordMatcher] 규칙으로 찾는다.
 *    상세 본문(우대사항 등)은 보지 않는다. 스치듯 나온 단어로 알림이 울리지 않게 하기 위해서다.
 *
 * 공고의 company, keywordList 는 호출자가 미리 읽어 둔다 (공고마다 추가 조회 방지).
 */
@Component
class JobSubscriptionMatcher(
    private val subscriptionRepository: SubscriptionRepository,
) {

    fun findMatches(jobPostings: List<JobPosting>): List<JobSubscriptionMatch> {
        if (jobPostings.isEmpty()) return emptyList()

        val keywordSubscriptions = subscriptionRepository.findAllByType(SubscriptionType.JOB_KEYWORD)
            .map { it to KeywordMatcher.tokens(it.keyword!!) }
            .filter { (_, tokens) -> tokens.isNotEmpty() }

        val companySubscriptions = jobPostings.mapNotNull { it.company?.id }.distinct()
            .chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { subscriptionRepository.findAllByTypeAndCompanyIdIn(SubscriptionType.JOB_COMPANY, it) }
            .groupBy { it.company!!.id!! }

        return jobPostings.flatMap { posting ->
            val byCompany = posting.company?.id?.let(companySubscriptions::get).orEmpty()
            val fields = searchableFields(posting)
            val byKeyword = keywordSubscriptions
                .filter { (_, tokens) -> KeywordMatcher.matches(tokens, fields) }
                .map { (subscription, _) -> subscription }
            (byCompany + byKeyword).map { JobSubscriptionMatch(posting, it) }
        }
    }

    private fun searchableFields(posting: JobPosting): List<String> =
        (listOf(posting.wantedTitle, posting.company?.corpNm, posting.jobsNm, posting.workRegion) + posting.keywordList)
            .mapNotNull { field -> field?.takeIf(String::isNotBlank)?.let(KeywordMatcher::normalize) }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
    }
}

data class JobSubscriptionMatch(val jobPosting: JobPosting, val subscription: Subscription)
