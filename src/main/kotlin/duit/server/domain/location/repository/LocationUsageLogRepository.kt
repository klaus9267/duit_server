package duit.server.domain.location.repository

import duit.server.domain.location.entity.LocationUsageLog
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.LocalDateTime

interface LocationUsageLogRepository : JpaRepository<LocationUsageLog, Long> {

    @Modifying
    @Query("DELETE FROM LocationUsageLog l WHERE l.usedAt < :before")
    fun deleteUsedBefore(before: LocalDateTime): Int

    fun countByUserId(userId: Long): Long
}
