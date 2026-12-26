package duit.server.domain.deadline.repository

import duit.server.domain.deadline.entity.DeadlineAlarmRun
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface DeadlineAlarmRunRepository : JpaRepository<DeadlineAlarmRun, LocalDateTime> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM DeadlineAlarmRun r WHERE r.slotAt < :before")
    fun deleteOlderThan(@Param("before") before: LocalDateTime): Int
}
