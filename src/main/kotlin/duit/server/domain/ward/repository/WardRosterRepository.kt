package duit.server.domain.ward.repository

import duit.server.domain.ward.entity.WardRoster
import duit.server.domain.ward.entity.WardRosterFill
import duit.server.domain.ward.entity.WardRosterFillId
import duit.server.domain.ward.entity.WardRosterRow
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

interface WardRosterRepository : JpaRepository<WardRoster, Long> {

    @Query("SELECT r FROM WardRoster r WHERE r.ward.id = :wardId AND r.monthStart = :monthStart")
    fun findByMonth(@Param("wardId") wardId: Long, @Param("monthStart") monthStart: LocalDate): WardRoster?

    @Query("SELECT r.monthStart FROM WardRoster r WHERE r.ward.id = :wardId ORDER BY r.monthStart")
    fun findMonths(@Param("wardId") wardId: Long): List<LocalDate>

    @Query("SELECT r.id FROM WardRoster r WHERE r.monthStart < :before")
    fun findIdsOlderThan(@Param("before") before: LocalDate): List<Long>
}

interface WardRosterRowRepository : JpaRepository<WardRosterRow, Long> {

    @Query("SELECT r FROM WardRosterRow r JOIN FETCH r.person WHERE r.roster.id = :rosterId ORDER BY r.id")
    fun findAllByRoster(@Param("rosterId") rosterId: Long): List<WardRosterRow>

    /** 한 사람의 줄 모두 (달 순서) */
    @Query("SELECT r FROM WardRosterRow r JOIN FETCH r.roster roster WHERE r.person.id = :personId ORDER BY roster.monthStart")
    fun findAllByPerson(@Param("personId") personId: Long): List<WardRosterRow>

    @Query("SELECT r FROM WardRosterRow r WHERE r.roster.id = :rosterId AND r.person.member.id = :memberId")
    fun findByMember(@Param("rosterId") rosterId: Long, @Param("memberId") memberId: Long): WardRosterRow?
}

interface WardRosterFillRepository : JpaRepository<WardRosterFill, WardRosterFillId> {

    /**
     * [userId] 의 그 달 달력을 근무표에 맞추라고 남긴다. 이미 남아 있으면 횟수를 올려, 앞서 맞추던 쪽이 지우지 못하게 한다.
     * 그사이 탈퇴한 회원이면 아무것도 하지 않는다
     */
    @Modifying
    @Query(
        "INSERT INTO ward_roster_fills (user_id, month_start, requested_at, request_count) " +
            "SELECT u.id, :monthStart, :requestedAt, 1 FROM users u WHERE u.id = :userId " +
            "ON DUPLICATE KEY UPDATE requested_at = :requestedAt, request_count = request_count + 1",
        nativeQuery = true,
    )
    fun request(
        @Param("userId") userId: Long,
        @Param("monthStart") monthStart: LocalDate,
        @Param("requestedAt") requestedAt: LocalDateTime,
    )

    @Query("SELECT f FROM WardRosterFill f WHERE f.id.userId = :userId ORDER BY f.id.monthStart")
    fun findAllByUser(@Param("userId") userId: Long): List<WardRosterFill>

    /** 맞추는 사이에 다시 남긴 것이면 지우지 않는다 */
    @Modifying
    @Query(
        "DELETE FROM WardRosterFill f " +
            "WHERE f.id.userId = :userId AND f.id.monthStart = :monthStart AND f.requestCount = :requestCount"
    )
    fun deleteDone(
        @Param("userId") userId: Long,
        @Param("monthStart") monthStart: LocalDate,
        @Param("requestCount") requestCount: Int,
    )

    @Query("SELECT DISTINCT f.id.userId FROM WardRosterFill f WHERE f.requestedAt < :before ORDER BY f.id.userId")
    fun findUserIdsLeftSince(@Param("before") before: LocalDateTime, limit: Limit): List<Long>

    @Modifying
    @Query("DELETE FROM WardRosterFill f WHERE f.requestedAt < :before")
    fun deleteAbandoned(@Param("before") before: LocalDateTime): Int
}
