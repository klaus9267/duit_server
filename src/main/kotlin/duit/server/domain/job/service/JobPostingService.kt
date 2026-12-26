package duit.server.domain.job.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.dto.pagination.CursorPageInfo
import duit.server.domain.common.dto.pagination.CursorPageResponse
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.job.dto.JobPostingCalendarRequest
import duit.server.domain.job.dto.JobPostingCalendarResponse
import duit.server.domain.job.dto.JobPostingCursor
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.JobPostingFilterParam
import duit.server.domain.job.dto.JobPostingResponse
import duit.server.domain.job.dto.LocationPrecision
import duit.server.domain.job.dto.SelectionScheduleResponse
import duit.server.domain.job.dto.encode
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.repository.CompanyBookmarkRepository
import duit.server.domain.job.repository.JobBookmarkRepository
import duit.server.domain.job.repository.JobPostingLocationRepository
import duit.server.domain.job.repository.JobPostingRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class JobPostingService(
    private val jobPostingRepository: JobPostingRepository,
    private val jobBookmarkRepository: JobBookmarkRepository,
    private val companyBookmarkRepository: CompanyBookmarkRepository,
    private val jobPostingLocationRepository: JobPostingLocationRepository,
    private val securityUtil: SecurityUtil,
    private val jobPostingQueryService: JobPostingQueryService,
) {
    fun getJobPostings(param: JobPostingCursorPaginationParam): CursorPageResponse<JobPostingResponse> {
        val currentUserId = securityUtil.getCurrentUserIdOrNull()
        val cursor = resolveCursor(param)

        val jobPostings = jobPostingRepository.findJobPostings(param, currentUserId, cursor)

        val hasNext = jobPostings.size > param.size
        val actualJobPostings = if (hasNext) jobPostings.dropLast(1) else jobPostings
        val distanceBuckets = distanceBuckets(param.locationQuery()?.origin, actualJobPostings)

        val nextCursor = if (hasNext && actualJobPostings.isNotEmpty()) {
            val last = actualJobPostings.last()
            JobPostingCursor.fromJobPosting(last, param.field, distanceBuckets[last.id]).encode()
        } else null

        val bookmarkedIds = if (currentUserId != null && actualJobPostings.isNotEmpty()) {
            jobBookmarkRepository.findBookmarkedJobPostingIds(currentUserId, actualJobPostings.map { it.id!! }).toSet()
        } else emptySet()
        val responses = actualJobPostings.map {
            JobPostingResponse.from(
                it,
                isBookmarked = it.id in bookmarkedIds,
                distanceKm = distanceBuckets[it.id]?.let(LocationPrecision::kilometers),
            )
        }

        return CursorPageResponse(
            content = responses,
            pageInfo = CursorPageInfo(
                hasNext = hasNext,
                nextCursor = nextCursor,
                pageSize = actualJobPostings.size
            )
        )
    }

    fun countJobPostings(filter: JobPostingFilterParam): Long =
        jobPostingRepository.countJobPostings(filter, securityUtil.getCurrentUserIdOrNull())

    /**
     * 트랜잭션을 열지 않는다(SUPPORTS): DB 조회는 JobPostingQueryService 의 짧은 트랜잭션에서 끝내고 캐시(Redis)는 그 밖에서 본다
     * (performance D-027). 전체 달력은 캐시한 그 달 공고에 사용자의 북마크 ID 를 덧입힌다 — 공고 ID 수백 개를 IN 으로 넘기지 않고
     * 사용자 북마크 ID 를 인덱스로만 읽는다
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun getCalendarJobPostings(request: JobPostingCalendarRequest): List<JobPostingCalendarResponse> {
        val currentUserId = securityUtil.getCurrentUserIdOrNull()
        val month = request.yearMonth()

        if (request.bookmarked) {
            val userId = currentUserId ?: throw AuthenticationCredentialsNotFoundException("인증이 필요합니다.")
            return jobPostingQueryService.findBookmarkedCalendarJobPostings(month, userId).map { it.copy(isBookmarked = true) }
        }

        val jobPostings = jobPostingQueryService.findCalendarJobPostings(month) // Spring @Cacheable 경유
        if (currentUserId == null || jobPostings.isEmpty()) return jobPostings

        val bookmarkedIds = jobPostingQueryService.findBookmarkedJobPostingIds(currentUserId)
        return jobPostings.map { it.copy(isBookmarked = it.id in bookmarkedIds) }
    }

    // 공고별 100m 거리 구간. 위치 조건이 있으면 목록 쿼리가 좌표를 찾은 공고만 고르므로 모두 값이 있다
    private fun distanceBuckets(origin: UtmkPoint?, jobPostings: List<JobPosting>): Map<Long, Long> {
        if (origin == null || jobPostings.isEmpty()) return emptyMap()
        return jobPostingLocationRepository.findCoordinates(jobPostings.map { it.id!! }).associate {
            it.jobPostingId to LocationPrecision.bucketOf(LocationPrecision.squaredDistance(origin, it.utmkX, it.utmkY))
        }
    }

    private fun resolveCursor(param: JobPostingCursorPaginationParam): JobPostingCursor? {
        val cursor = param.cursor?.let { JobPostingCursor.decode(it, param.field) } ?: return null
        if (cursor !is JobPostingCursor.CreatedAtCursor || cursor.postedAt != null) return cursor

        val postedAt = jobPostingRepository.findById(cursor.id)
            .orElseThrow { IllegalArgumentException("존재하지 않는 커서 기준 공고입니다") }
            .postedAt
        return cursor.copy(postedAt = postedAt)
    }

    fun getJobPostingDetail(jobPostingId: Long): JobPostingResponse {
        val detail = jobPostingRepository.findDetailById(jobPostingId).firstOrNull()
            ?: throw EntityNotFoundException("JobPosting을(를) 찾을 수 없습니다: $jobPostingId")
        val jobPosting = detail.jobPosting
        val currentUserId = securityUtil.getCurrentUserIdOrNull()

        val isBookmarked = currentUserId?.let {
            jobBookmarkRepository.findBookmarkedJobPostingIds(it, listOf(jobPosting.id!!)).isNotEmpty()
        } ?: false
        // 상세 화면의 회사 카드가 북마크 상태를 바로 보여 준다
        val isCompanyBookmarked = currentUserId != null && jobPosting.company?.id
            ?.let { companyBookmarkRepository.existsByCompanyIdAndUserId(it, currentUserId) } == true

        return JobPostingResponse.from(
            jobPosting,
            isBookmarked,
            isCompanyBookmarked,
            // 내려간 공고는 더 확인하지 않으므로 출처를 읽은 때가 그 공고를 확인한 때가 아니다
            checkedAt = detail.sourceCheckedAt.takeIf { jobPosting.isActive },
            selectionSchedule = SelectionScheduleResponse.of(jobPosting),
        )
    }
}
