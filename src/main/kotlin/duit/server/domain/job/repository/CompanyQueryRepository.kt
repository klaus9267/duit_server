package duit.server.domain.job.repository

import com.querydsl.core.types.dsl.CaseBuilder
import com.querydsl.core.types.dsl.Expressions
import com.querydsl.core.types.dsl.StringExpression
import com.querydsl.jpa.impl.JPAQueryFactory
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.QCompany
import duit.server.domain.job.entity.QJobPosting
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

/** 회사와 지금 목록에 보이는 그 회사 공고 수 */
data class CompanyListing(val company: Company, val activeJobPostingCount: Long)

/**
 * 회사 찾기. "진행 중 공고" 는 채용 목록과 같은 기준([JobPostingListing])으로 센다.
 *
 * 그룹 집계는 회사 ID·이름만으로 하고, 회사 행은 ID 로 이어서 읽는다 (H2·MySQL 모두 GROUP BY 규칙을 지키게).
 */
@Repository
class CompanyQueryRepository(
    private val queryFactory: JPAQueryFactory,
) {
    private val company = QCompany.company
    private val openPosting = QJobPosting("openPosting")
    private val openCount = openPosting.id.count()

    /**
     * [keyword] 가 없으면 지금 진행 중 공고가 있는 회사를 공고 많은 순으로.
     * 있으면 이름에 키워드가 들어간 회사 전부(공백([NAME_SPACES])·대소문자 무시)를 이름이 정확히 같은 회사, 이름이 키워드로 시작하는 회사,
     * 공고 많은 순으로. 지금 공고가 없는 회사도 찾아서 북마크·새 공고 알림을 걸 수 있게 한다.
     */
    fun searchCompanies(keyword: String?, pageable: Pageable): Page<CompanyListing> {
        val normalizedKeyword = keyword?.let(::normalizeName)?.takeIf(String::isNotEmpty)
        return if (normalizedKeyword == null) browse(pageable) else search(normalizedKeyword, pageable)
    }

    /** 회사별 지금 목록에 보이는 공고 수. 공고가 없는 회사는 결과에 없다 */
    fun countActiveJobPostings(companyIds: Collection<Long>): Map<Long, Long> {
        if (companyIds.isEmpty()) return emptyMap()
        return queryFactory
            .select(openPosting.company().id, openCount)
            .from(openPosting)
            .where(openPosting.company().id.`in`(companyIds), JobPostingListing.open(openPosting))
            .groupBy(openPosting.company().id)
            .fetch()
            .associate { it.get(0, Long::class.java)!! to it.get(1, Long::class.java)!! }
    }

    private fun browse(pageable: Pageable): Page<CompanyListing> {
        val rows = queryFactory
            .select(company.id, openCount)
            .from(openPosting)
            .join(openPosting.company(), company)
            .where(JobPostingListing.open(openPosting), company.corpNm.isNotNull)
            .groupBy(company.id, company.corpNm)
            .orderBy(openCount.desc(), company.corpNm.asc(), company.id.asc())
            .offset(pageable.offset)
            .limit(pageable.pageSize.toLong())
            .fetch()
            .map { it.get(company.id)!! to it.get(openCount)!! }

        val total = queryFactory
            .select(company.id.countDistinct())
            .from(openPosting)
            .join(openPosting.company(), company)
            .where(JobPostingListing.open(openPosting), company.corpNm.isNotNull)
            .fetchOne() ?: 0L
        return PageImpl(toListings(rows), pageable, total)
    }

    private fun search(normalizedKeyword: String, pageable: Pageable): Page<CompanyListing> {
        val name = normalizedName()
        val matchesName = name.contains(normalizedKeyword)
        val relevance = CaseBuilder()
            .`when`(name.eq(normalizedKeyword)).then(0)
            .`when`(name.startsWith(normalizedKeyword)).then(1)
            .otherwise(2)

        val rows = queryFactory
            .select(company.id, openCount)
            .from(company)
            .leftJoin(company.jobPostings, openPosting).on(JobPostingListing.open(openPosting))
            .where(company.corpNm.isNotNull, matchesName)
            .groupBy(company.id, company.corpNm)
            .orderBy(relevance.asc(), openCount.desc(), company.corpNm.asc(), company.id.asc())
            .offset(pageable.offset)
            .limit(pageable.pageSize.toLong())
            .fetch()
            .map { it.get(company.id)!! to it.get(openCount)!! }

        val total = queryFactory
            .select(company.count())
            .from(company)
            .where(company.corpNm.isNotNull, matchesName)
            .fetchOne() ?: 0L
        return PageImpl(toListings(rows), pageable, total)
    }

    private fun toListings(rows: List<Pair<Long, Long>>): List<CompanyListing> {
        if (rows.isEmpty()) return emptyList()
        val companies = queryFactory.selectFrom(company)
            .where(company.id.`in`(rows.map { it.first }))
            .fetch()
            .associateBy { it.id!! }
        return rows.mapNotNull { (id, count) -> companies[id]?.let { CompanyListing(it, count) } }
    }

    /** 비교용 회사 이름: [NAME_SPACES] 를 모두 빼고 소문자로. 키워드도 [normalizeName] 으로 똑같이 다듬는다 */
    private fun normalizedName(): StringExpression =
        NAME_SPACES.fold<String, StringExpression>(company.corpNm) { name, space ->
            Expressions.stringTemplate("replace({0}, {1}, '')", name, Expressions.constant(space))
        }.lower()

    private fun normalizeName(keyword: String): String =
        NAME_SPACES.fold(keyword) { name, space -> name.replace(space, "") }.lowercase()

    companion object {
        /**
         * 이름을 비교할 때 무시하는 공백. DB 와 키워드 양쪽에서 같은 문자를 뺀다.
         * 공공 데이터의 회사 이름과 한글 입력기는 줄바꿈 없는 공백(U+00A0)이나 전각 공백(U+3000)을 쓰기도 한다
         */
        internal val NAME_SPACES = listOf(" ", "\t", "\n", "\r", "\u00A0", "\u3000")
    }
}
