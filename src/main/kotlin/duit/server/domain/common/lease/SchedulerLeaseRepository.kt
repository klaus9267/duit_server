package duit.server.domain.common.lease

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface SchedulerLeaseRepository : JpaRepository<SchedulerLease, String> {

    /** 비었거나, 끝났거나, 내가 잡은 임대만 가져간다. 한 행 UPDATE 라 두 서버가 함께 불러도 한쪽만 1을 받는다 */
    @Modifying(clearAutomatically = true)
    @Query(
        "UPDATE SchedulerLease l SET l.owner = :owner, l.leaseUntil = :until " +
            "WHERE l.name = :name AND (l.leaseUntil IS NULL OR l.leaseUntil < :now OR l.owner = :owner)"
    )
    fun tryAcquire(
        @Param("name") name: String,
        @Param("owner") owner: String,
        @Param("now") now: LocalDateTime,
        @Param("until") until: LocalDateTime,
    ): Int

    @Modifying(clearAutomatically = true)
    @Query("UPDATE SchedulerLease l SET l.owner = NULL, l.leaseUntil = NULL WHERE l.name = :name AND l.owner = :owner")
    fun release(@Param("name") name: String, @Param("owner") owner: String): Int
}
