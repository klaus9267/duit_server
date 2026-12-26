package duit.server.domain.duty.repository

import duit.server.domain.duty.entity.DutyDay
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.sync.repository.SyncedRowRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface DutyDayRepository : SyncedRowRepository<DutyDay, DutyDayId> {

    @Query("SELECT d FROM DutyDay d WHERE d.id.userId = :userId AND d.id.dutyDate BETWEEN :from AND :to")
    fun findAllByPeriod(
        @Param("userId") userId: Long,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
    ): List<DutyDay>
}
