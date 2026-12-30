package duit.server.domain.job.repository

import duit.server.domain.job.dto.JobPostingCalendarResponse
import duit.server.domain.job.dto.JobPostingCursor
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import duit.server.domain.job.dto.JobPostingFilterParam
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SourceType
import java.time.LocalDateTime
import java.time.YearMonth

interface JobPostingRepositoryCustom {
    fun findJobPostings(
        param: JobPostingCursorPaginationParam,
        currentUserId: Long?,
        cursor: JobPostingCursor?,
    ): List<JobPosting>

    /** [filter] 로 [findJobPostings] 를 끝까지 넘겼을 때 나오는 공고 수 */
    fun countJobPostings(filter: JobPostingFilterParam, currentUserId: Long?): Long

    /** 등록일이나 마감일이 [month] 에 있는 공고 (북마크 정보 미포함). [bookmarkedBy] 가 있으면 그 사용자가 북마크한 공고만 */
    fun findCalendarJobPostings(month: YearMonth, bookmarkedBy: Long?): List<JobPostingCalendarResponse>

    fun findActiveDuplicateCandidates(sourceType: SourceType): List<JobPostingDuplicateCandidate>

    /**
     * [sourceTypes] 출처의 목록 노출 대상 활성 공고 중 마감일이 [expiresAts] 중 하나이거나, 마감일 없이 [postedFrom]~[postedTo] 에
     * 등록됐거나, ID 가 [ids] 에 있는 공고
     */
    fun findActiveDuplicateTargets(
        sourceTypes: Collection<SourceType>,
        expiresAts: Set<LocalDateTime>,
        postedFrom: LocalDateTime,
        postedTo: LocalDateTime,
        ids: Set<Long> = emptySet(),
    ): List<JobPostingDuplicateCandidate>
}
