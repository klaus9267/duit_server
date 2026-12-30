package duit.server.domain.job.repository

import duit.server.domain.job.entity.JobBookmark
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface JobBookmarkRepository : JpaRepository<JobBookmark, Long> {

    fun findByJobPostingIdAndUserId(jobPostingId: Long, userId: Long): JobBookmark?

    @Query("SELECT jb.jobPosting.id FROM JobBookmark jb WHERE jb.user.id = :userId AND jb.jobPosting.id IN :jobPostingIds")
    fun findBookmarkedJobPostingIds(userId: Long, jobPostingIds: List<Long>): List<Long>

    // UNIQUE(user_id, job_posting_id) 인덱스만 읽는다
    @Query("SELECT jb.jobPosting.id FROM JobBookmark jb WHERE jb.user.id = :userId")
    fun findJobPostingIdsByUserId(userId: Long): List<Long>

    @Modifying
    @Query("DELETE FROM JobBookmark jb WHERE jb.user.id = :userId")
    fun deleteAllByUserId(@Param("userId") userId: Long): Int
}
