package duit.server.domain.job.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.dto.pagination.PageInfo
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.job.dto.CompanyDetailResponse
import duit.server.domain.job.dto.CompanySearchParam
import duit.server.domain.job.dto.CompanySummaryResponse
import duit.server.domain.job.repository.CompanyBookmarkRepository
import duit.server.domain.job.repository.CompanyQueryRepository
import duit.server.domain.job.repository.JobCompanyRepository
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class CompanyService(
    private val jobCompanyRepository: JobCompanyRepository,
    private val companyBookmarkRepository: CompanyBookmarkRepository,
    private val companyQueryRepository: CompanyQueryRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val securityUtil: SecurityUtil,
) {

    fun searchCompanies(param: CompanySearchParam): PageResponse<CompanySummaryResponse> {
        val page = companyQueryRepository.searchCompanies(param.keyword, param.toPageable())
        val bookmarkedIds = securityUtil.getCurrentUserIdOrNull()
            ?.takeIf { page.hasContent() }
            ?.let { userId -> companyBookmarkRepository.findBookmarkedCompanyIds(userId, page.content.map { it.company.id!! }) }
            .orEmpty()
            .toSet()

        return PageResponse(
            content = page.content.map {
                CompanySummaryResponse.from(it.company, it.activeJobPostingCount, isBookmarked = it.company.id in bookmarkedIds)
            },
            pageInfo = PageInfo.from(page),
        )
    }

    fun getCompanyDetail(companyId: Long): CompanyDetailResponse {
        val company = jobCompanyRepository.findByIdOrThrow(companyId)
        val currentUserId = securityUtil.getCurrentUserIdOrNull()

        val isBookmarked = currentUserId?.let { companyBookmarkRepository.existsByCompanyIdAndUserId(companyId, it) } ?: false
        val subscriptionId = currentUserId?.let {
            subscriptionRepository.findFirstByUserIdAndTypeAndCompanyId(it, SubscriptionType.JOB_COMPANY, companyId)?.id
        }

        return CompanyDetailResponse.from(
            company = company,
            isBookmarked = isBookmarked,
            activeJobPostingCount = companyQueryRepository.countActiveJobPostings(listOf(companyId))[companyId] ?: 0L,
            bookmarkCount = companyBookmarkRepository.countByCompanyId(companyId),
            subscriptionId = subscriptionId,
        )
    }

    fun getBookmarkedCompanies(): List<CompanySummaryResponse> {
        val currentUserId = securityUtil.getCurrentUserId()
        val companies = companyBookmarkRepository.findBookmarkedCompaniesByUserId(currentUserId)
        val counts = companyQueryRepository.countActiveJobPostings(companies.map { it.id!! })
        return companies.map { CompanySummaryResponse.from(it, counts[it.id] ?: 0L, isBookmarked = true) }
    }
}
