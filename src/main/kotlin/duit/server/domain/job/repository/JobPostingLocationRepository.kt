package duit.server.domain.job.repository

import duit.server.domain.job.dto.JobPostingAddressSource
import duit.server.domain.job.dto.JobPostingCoordinate
import duit.server.domain.job.entity.JobPostingLocation
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface JobPostingLocationRepository : JpaRepository<JobPostingLocation, Long> {

    /** 아직 매핑이 없거나, 매핑 뒤에 내용이 바뀐 활성 공고 */
    @Query(
        """
        SELECT new duit.server.domain.job.dto.JobPostingAddressSource(jp.id, jp.workRegion)
        FROM JobPosting jp
        LEFT JOIN JobPostingLocation l ON l.jobPostingId = jp.id
        WHERE jp.isActive = true
          AND jp.workRegion IS NOT NULL AND jp.workRegion <> ''
          AND (l.jobPostingId IS NULL OR jp.updatedAt > l.updatedAt)
        ORDER BY jp.id
        """
    )
    fun findPostingsNeedingMapping(pageable: Pageable): List<JobPostingAddressSource>

    @Query(
        """
        SELECT new duit.server.domain.job.dto.JobPostingCoordinate(l.jobPostingId, al.utmkX, al.utmkY)
        FROM JobPostingLocation l JOIN l.addressLocation al
        WHERE l.jobPostingId IN :jobPostingIds
          AND al.status = duit.server.domain.job.entity.AddressLocationStatus.RESOLVED
          AND al.utmkX IS NOT NULL AND al.utmkY IS NOT NULL
        """
    )
    fun findCoordinates(@Param("jobPostingIds") jobPostingIds: Collection<Long>): List<JobPostingCoordinate>
}
