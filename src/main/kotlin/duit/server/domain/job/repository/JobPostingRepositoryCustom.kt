package duit.server.domain.job.repository

import duit.server.domain.job.dto.JobPostingCursor
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SourceType
import java.time.LocalDateTime

interface JobPostingRepositoryCustom {
    fun findJobPostings(
        param: JobPostingCursorPaginationParam,
        currentUserId: Long?,
        cursor: JobPostingCursor?,
    ): List<JobPosting>

    fun findActiveDuplicateCandidates(sourceType: SourceType): List<JobPostingDuplicateCandidate>

    /** 마감일이 [expiresAts] 중 하나이거나, 마감일 없이 [postedFrom]~[postedTo] 에 등록된 활성 공고 */
    fun findActiveDuplicateTargets(
        sourceType: SourceType,
        expiresAts: Set<LocalDateTime>,
        postedFrom: LocalDateTime,
        postedTo: LocalDateTime,
    ): List<JobPostingDuplicateCandidate>
}
