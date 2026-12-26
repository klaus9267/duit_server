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

    /** 근무가 정해진 날만 준다 */
    @Query(
        "SELECT new duit.server.domain.duty.repository.DutyDayRow(d.id.userId, d.id.dutyDate, d.detail.typeId) FROM DutyDay d " +
            "WHERE d.id.userId IN :userIds AND d.id.dutyDate BETWEEN :from AND :to " +
            "AND d.stamp.deleted = FALSE AND d.detail.typeId IS NOT NULL"
    )
    fun findDutyDays(
        @Param("userIds") userIds: Collection<Long>,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
    ): List<DutyDayRow>
}

data class DutyDayRow(val userId: Long, val date: LocalDate, val typeId: String)
