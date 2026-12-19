package duit.server.domain.job.repository

import duit.server.domain.job.entity.AddressLocation
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface AddressLocationRepository : JpaRepository<AddressLocation, Long> {

    fun findAllByAddressIn(addresses: Collection<String>): List<AddressLocation>

    fun findByAddress(address: String): AddressLocation?

    /** 좌표를 찾을 차례가 된 주소 중 활성 공고가 쓰는 것만 (마감된 공고 주소로 호출 한도를 쓰지 않게) */
    @Query(
        """
        SELECT al FROM AddressLocation al
        WHERE al.status <> duit.server.domain.job.entity.AddressLocationStatus.RESOLVED
          AND (al.nextAttemptAt IS NULL OR al.nextAttemptAt <= :now)
          AND EXISTS (
              SELECT 1 FROM JobPostingLocation l, JobPosting jp
              WHERE l.addressLocation = al AND jp.id = l.jobPostingId AND jp.isActive = true
          )
        ORDER BY al.id
        """
    )
    fun findDueForGeocoding(@Param("now") now: LocalDateTime, pageable: Pageable): List<AddressLocation>
}
