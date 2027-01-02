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

    /** 근무가 정해진 날 수 */
    @Query("SELECT COUNT(d) FROM DutyDay d WHERE d.id.userId = :userId AND d.stamp.deleted = FALSE AND d.detail.typeId IS NOT NULL")
    fun countDutyDays(@Param("userId") userId: Long): Long

    /** [wardId] 가 아닌 병동의 근무표가 채웠고 사람이 고치지 않은 날 */
    @Query(
        "SELECT new duit.server.domain.duty.repository.DutyDayRow(d.id.userId, d.id.dutyDate, d.detail.typeId) FROM DutyDay d " +
            "WHERE d.id.userId IN :userIds AND d.id.dutyDate BETWEEN :from AND :to " +
            "AND d.stamp.deleted = FALSE AND d.detail.typeId = d.rosterTypeId AND d.rosterWardId <> :wardId"
    )
    fun findDutyDaysOfOtherWards(
        @Param("userIds") userIds: Collection<Long>,
        @Param("wardId") wardId: Long,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
    ): List<DutyDayRow>

    /** [wardId] 의 근무표와 다르게 적어 둔 날과 근무표에 적힌 근무 (날짜순) */
    @Query(
        "SELECT new duit.server.domain.duty.repository.RosterDifferenceRow(d.id.dutyDate, d.rosterTypeId) FROM DutyDay d " +
            "WHERE d.id.userId = :userId AND d.id.dutyDate BETWEEN :from AND :to " +
            "AND (d.rosterWardId IS NULL OR d.rosterWardId = :wardId) " +
            "AND d.rosterTypeId IS NOT NULL AND (d.detail.typeId IS NULL OR d.detail.typeId <> d.rosterTypeId) ORDER BY d.id.dutyDate"
    )
    fun findRosterDifferences(
        @Param("userId") userId: Long,
        @Param("wardId") wardId: Long,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
    ): List<RosterDifferenceRow>
}

data class DutyDayRow(val userId: Long, val date: LocalDate, val typeId: String)

data class RosterDifferenceRow(val date: LocalDate, val typeId: String)
