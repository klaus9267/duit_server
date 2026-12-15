package duit.server.domain.job.service

import duit.server.domain.job.dto.JobPostingCalendarResponse
import duit.server.domain.job.repository.JobBookmarkRepository
import duit.server.domain.job.repository.JobPostingRepository
import org.springframework.cache.annotation.Cacheable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.YearMonth

/**
 * 채용공고 달력의 DB 조회. @Cacheable 은 다른 빈에서 불러야 프록시를 타고, 캐시(Redis) 호출은 커넥션을 반납한 뒤에 해야 하므로
 * 트랜잭션을 여기서 짧게 끝낸다 (EventQueryService 와 같은 구조, performance D-027)
 */
@Service
@Transactional(readOnly = true)
class JobPostingQueryService(
    private val jobPostingRepository: JobPostingRepository,
    private val jobBookmarkRepository: JobBookmarkRepository,
) {
    /** 그 달 공고 전체 (북마크 정보 미포함). 모든 사용자가 같은 결과를 보므로 달별로 캐시하고, 수집이 끝나면 비운다 */
    @Cacheable(cacheNames = [CALENDAR_CACHE], key = "#month.toString()")
    fun findCalendarJobPostings(month: YearMonth): List<JobPostingCalendarResponse> =
        jobPostingRepository.findCalendarJobPostings(month, bookmarkedBy = null)

    /** 북마크 달력은 다른 출처와 겹친 공고도 보여 줘 전체 달력의 부분집합이 아니다. 사용자 북마크에서 출발하는 작은 조회라 캐시하지 않는다 */
    fun findBookmarkedCalendarJobPostings(month: YearMonth, userId: Long): List<JobPostingCalendarResponse> =
        jobPostingRepository.findCalendarJobPostings(month, bookmarkedBy = userId)

    fun findBookmarkedJobPostingIds(userId: Long): Set<Long> =
        jobBookmarkRepository.findJobPostingIdsByUserId(userId).toSet()

    companion object {
        const val CALENDAR_CACHE = "job-calendar"
    }
}
