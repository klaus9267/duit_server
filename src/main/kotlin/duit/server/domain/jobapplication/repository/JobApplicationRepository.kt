package duit.server.domain.jobapplication.repository

import duit.server.domain.job.repository.JobPostingDetailRow
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationId
import duit.server.domain.sync.repository.SyncedRowRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface JobApplicationRepository : SyncedRowRepository<JobApplication, JobApplicationId> {

    /** 지운 것까지 센다 */
    @Query("SELECT COUNT(a) FROM JobApplication a WHERE a.id.userId = :userId")
    fun countByUserId(@Param("userId") userId: Long): Long

    /** 지운 것까지 찾는다 */
    @Query("SELECT a FROM JobApplication a WHERE a.id.userId = :userId AND a.id.jobPostingId IN :jobPostingIds")
    fun findAllByUserIdAndJobPostingIdIn(
        @Param("userId") userId: Long,
        @Param("jobPostingIds") jobPostingIds: Collection<Long>,
    ): List<JobApplication>

    @Query("SELECT a FROM JobApplication a WHERE a.id.jobPostingId IN :jobPostingIds AND a.stamp.deleted = FALSE")
    fun findAllByJobPostingIdIn(@Param("jobPostingIds") jobPostingIds: Collection<Long>): List<JobApplication>

    /** 누군가의 지원 일정에 있는 진행 중인 공고 */
    @Query(
        "SELECT p.id FROM JobPosting p WHERE p.isActive = TRUE " +
            "AND EXISTS (SELECT 1 FROM JobApplication a WHERE a.id.jobPostingId = p.id AND a.stamp.deleted = FALSE) ORDER BY p.id"
    )
    fun findOpenJobPostingIds(): List<Long>

    /** 지원 일정에 있는 공고. 지워진 공고는 빠진다 */
    @Query(
        "SELECT p AS jobPosting, s.lastFullSyncAt AS sourceCheckedAt FROM JobApplication a " +
            "JOIN JobPosting p ON p.id = a.id.jobPostingId LEFT JOIN FETCH p.company " +
            "LEFT JOIN JobSyncState s ON s.sourceType = p.sourceType " +
            "WHERE a.id.userId = :userId AND a.stamp.deleted = FALSE ORDER BY p.id"
    )
    fun findJobPostings(@Param("userId") userId: Long): List<JobPostingDetailRow>
}
