package duit.server.domain.alarm.repository

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface AlarmRepository : JpaRepository<Alarm, Long> {

    fun existsByUserIdAndEventIdAndType(userId: Long, eventId: Long, type: AlarmType): Boolean

    fun existsByUserIdAndJobPostingIdAndType(userId: Long, jobPostingId: Long, type: AlarmType): Boolean

    // ─────────────────────────────────────────────────────────────────────
    // 구독 알람 — 한 사용자에게 같은 대상의 알람은 사유가 여러 개여도 한 건만 만든다
    // ─────────────────────────────────────────────────────────────────────
    @Query("SELECT a.user.id FROM Alarm a WHERE a.event.id = :eventId AND a.type IN :types")
    fun findUserIdsByEventIdAndTypeIn(
        @Param("eventId") eventId: Long,
        @Param("types") types: Collection<AlarmType>,
    ): List<Long>

    @Query(
        "SELECT new duit.server.domain.alarm.repository.UserJobPostingKey(a.user.id, a.jobPosting.id) " +
            "FROM Alarm a WHERE a.jobPosting.id IN :jobPostingIds AND a.type IN :types"
    )
    fun findUserJobPostingKeys(
        @Param("jobPostingIds") jobPostingIds: Collection<Long>,
        @Param("types") types: Collection<AlarmType>,
    ): List<UserJobPostingKey>

    /** 아침 묶음 푸시: [from, to) 에 만들어졌고 아직 읽지 않은 알람 (최신 순) */
    @EntityGraph(attributePaths = ["user", "event", "jobPosting", "jobPosting.company"])
    @Query(
        "SELECT a FROM Alarm a WHERE a.type IN :types AND a.isRead = false " +
            "AND a.createdAt >= :from AND a.createdAt < :to ORDER BY a.id DESC"
    )
    fun findUnreadCreatedBetween(
        @Param("types") types: Collection<AlarmType>,
        @Param("from") from: LocalDateTime,
        @Param("to") to: LocalDateTime,
    ): List<Alarm>

    // ─────────────────────────────────────────────────────────────────────
    // V1 호환용 — 이벤트 알람만 (event IS NOT NULL)
    // ─────────────────────────────────────────────────────────────────────
    @EntityGraph(attributePaths = ["event"])
    fun findByUserIdAndEventIsNotNull(userId: Long, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event"])
    fun findByUserIdAndEventIsNotNullAndIsRead(userId: Long, isRead: Boolean, pageable: Pageable): Page<Alarm>

    // ─────────────────────────────────────────────────────────────────────
    // V2 — 모든 알람 (event 또는 jobPosting). Phase 3 에서 사용 시작
    // ─────────────────────────────────────────────────────────────────────
    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserId(userId: Long, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserIdAndIsRead(userId: Long, isRead: Boolean, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserIdAndId(userId: Long, id: Long): Alarm?

    @Modifying
    fun deleteByUserId(userId: Long)

    @Modifying
    fun deleteByUserIdAndIsRead(userId: Long, isRead: Boolean)
}

data class UserJobPostingKey(val userId: Long, val jobPostingId: Long)
