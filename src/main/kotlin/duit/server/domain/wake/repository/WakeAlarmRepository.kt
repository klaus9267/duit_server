package duit.server.domain.wake.repository

import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.wake.entity.WakeAlarmKind
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

interface WakeAlarmRepository : JpaRepository<WakeAlarm, Long> {

    @Query("SELECT a FROM WakeAlarm a WHERE a.phone.userId = :userId")
    fun findAllByUser(@Param("userId") userId: Long): List<WakeAlarm>

    @Query("SELECT a FROM WakeAlarm a WHERE a.phone.userId = :userId AND a.ringsAt >= :since ORDER BY a.ringsAt")
    fun findAllSince(@Param("userId") userId: Long, @Param("since") since: LocalDateTime): List<WakeAlarm>

    @Query("SELECT a FROM WakeAlarm a WHERE a.phone.userId = :userId AND a.dutyDate = :dutyDate AND a.kind = :kind")
    fun findByKey(
        @Param("userId") userId: Long,
        @Param("dutyDate") dutyDate: LocalDate,
        @Param("kind") kind: WakeAlarmKind,
    ): WakeAlarm?

    /** 여러 사람의 그날 알람. 로그아웃한 폰의 것은 빠진다 */
    @Query(
        "SELECT a FROM WakeAlarm a JOIN FETCH a.phone phone JOIN FETCH phone.loginDevice device " +
            "WHERE phone.userId IN :userIds AND a.dutyDate = :dutyDate AND a.kind = :kind AND device.sessionNo = phone.sessionNo"
    )
    fun findAllOf(
        @Param("userIds") userIds: Collection<Long>,
        @Param("dutyDate") dutyDate: LocalDate,
        @Param("kind") kind: WakeAlarmKind,
    ): List<WakeAlarm>

    /** [from]~[until] 에 울렸는데 일어났다는 답이 없고 아직 살피지 않은 알람 (먼저 울린 것부터). 로그아웃한 폰의 것은 빠진다 */
    @Query(
        "SELECT new duit.server.domain.wake.repository.UnansweredAlarm(a.id, phone.userId) " +
            "FROM WakeAlarm a JOIN a.phone phone JOIN phone.loginDevice device " +
            "WHERE a.ringsAt BETWEEN :from AND :until AND a.awakeAt IS NULL AND a.checkedAt IS NULL " +
            "AND device.sessionNo = phone.sessionNo ORDER BY a.ringsAt, a.id"
    )
    fun findUnanswered(@Param("from") from: LocalDateTime, @Param("until") until: LocalDateTime): List<UnansweredAlarm>

    /** [userIds] 가 답이 없다고 [helperId] 에게 [since] 뒤로 알린 것 (먼저 알린 것부터) */
    @Query(
        "SELECT new duit.server.domain.wake.repository.WakeAlert(a.phone.userId, a.checkedAt, a.awakeAt) FROM WakeAlarm a " +
            "WHERE a.phone.userId IN :userIds AND a.alertedHelperId = :helperId AND a.checkedAt >= :since ORDER BY a.checkedAt"
    )
    fun findAlerts(
        @Param("userIds") userIds: Collection<Long>,
        @Param("helperId") helperId: Long,
        @Param("since") since: LocalDateTime,
    ): List<WakeAlert>

    /** 깨운 때를 적는다. [before] 뒤에 이미 깨웠거나 그사이 일어났으면 0 */
    @Modifying
    @Query(
        "UPDATE WakeAlarm a SET a.nudgedAt = :now " +
            "WHERE a.id = :alarmId AND a.awakeAt IS NULL AND (a.nudgedAt IS NULL OR a.nudgedAt < :before)"
    )
    fun updateNudgedAt(@Param("alarmId") alarmId: Long, @Param("now") now: LocalDateTime, @Param("before") before: LocalDateTime): Int

    /** 먼저 울린 것부터 번호만 */
    @Query("SELECT a.id FROM WakeAlarm a WHERE a.ringsAt < :before ORDER BY a.ringsAt")
    fun findIdsBefore(@Param("before") before: LocalDateTime, limit: Limit): List<Long>
}

data class UnansweredAlarm(val id: Long, val userId: Long)

data class WakeAlert(val userId: Long, val alertedAt: LocalDateTime, val awakeAt: LocalDateTime?)
