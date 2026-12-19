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

interface AlarmRepository : JpaRepository<Alarm, Long> {

    fun existsByUserIdAndEventIdAndType(userId: Long, eventId: Long, type: AlarmType): Boolean

    fun existsByUserIdAndJobPostingIdAndType(userId: Long, jobPostingId: Long, type: AlarmType): Boolean

    /** 지우는 공고를 가리키는 알람. 알람은 공고를 외래 키로 가리켜 공고보다 먼저 지운다 */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Alarm a WHERE a.jobPosting.id IN :jobPostingIds")
    fun deleteByJobPostingIdIn(@Param("jobPostingIds") jobPostingIds: Collection<Long>): Int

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

    // ─────────────────────────────────────────────────────────────────────
    // 아침 푸시 — 조용한 시간이라 미뤄 둔 푸시 (pushPending)
    // ─────────────────────────────────────────────────────────────────────

    /**
     * 미뤄 둔 푸시가 남은 알람을 잠그고 ID 를 돌려준다.
     * 다른 서버(blue-green 전환 중)가 같이 돌면 먼저 잠근 쪽이 끝날 때까지 기다렸다가, 이미 보낸 알람은 건너뛴다.
     */
    @Query(value = "SELECT id FROM alarms WHERE push_pending = TRUE ORDER BY id FOR UPDATE", nativeQuery = true)
    fun lockPushPendingIds(): List<Long>

    /** 푸시 문구에 쓰는 것과 함께, 최신 순 */
    @EntityGraph(attributePaths = ["user", "user.admin", "event", "event.view", "jobPosting", "jobPosting.company", "volunteerProgram", "volunteerProgram.organization"])
    @Query("SELECT a FROM Alarm a WHERE a.id IN :ids ORDER BY a.id DESC")
    fun findAllWithPushTargetByIdIn(@Param("ids") ids: Collection<Long>): List<Alarm>

    @Modifying
    @Query("UPDATE Alarm a SET a.pushPending = false WHERE a.id IN :ids")
    fun clearPushPending(@Param("ids") ids: Collection<Long>): Int

    // ─────────────────────────────────────────────────────────────────────
    // V1 호환용 — 이벤트 알람만 (event IS NOT NULL)
    // ─────────────────────────────────────────────────────────────────────
    @EntityGraph(attributePaths = ["event"])
    fun findByUserIdAndEventIsNotNull(userId: Long, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event"])
    fun findByUserIdAndEventIsNotNullAndIsRead(userId: Long, isRead: Boolean, pageable: Pageable): Page<Alarm>

    // ─────────────────────────────────────────────────────────────────────
    // V2 — 모든 알람 (event, jobPosting, volunteerProgram).
    // 봉사 알람은 봉사 화면이 있는 앱만 받는다 (includeVolunteer) — 옛 앱은 대상이 없는 알람을 그리지 못한다
    // ─────────────────────────────────────────────────────────────────────
    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company", "volunteerProgram", "volunteerProgram.organization"])
    fun findByUserId(userId: Long, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company", "volunteerProgram", "volunteerProgram.organization"])
    fun findByUserIdAndIsRead(userId: Long, isRead: Boolean, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserIdAndVolunteerProgramIsNull(userId: Long, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserIdAndIsReadAndVolunteerProgramIsNull(userId: Long, isRead: Boolean, pageable: Pageable): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserIdAndId(userId: Long, id: Long): Alarm?

    // ─────────────────────────────────────────────────────────────────────
    // 봉사 알람 — 한 사용자에게 같은 카드의 구독 알람은 한 건 (다시 열리면 그 알람을 다시 올린다)
    // ─────────────────────────────────────────────────────────────────────
    @Query("SELECT a FROM Alarm a WHERE a.volunteerProgram.id IN :programIds AND a.type IN :types")
    fun findAllByVolunteerProgramIdInAndTypeIn(
        @Param("programIds") programIds: Collection<Long>,
        @Param("types") types: Collection<AlarmType>,
    ): List<Alarm>

    /** 행사 구독으로 이미 알린 사용자 (같은 봉사를 DU-IT 행사로 먼저 알렸다) */
    @Query("SELECT a.event.id AS eventId, a.user.id AS userId FROM Alarm a WHERE a.event.id IN :eventIds AND a.type IN :types")
    fun findEventAlarmUsers(
        @Param("eventIds") eventIds: Collection<Long>,
        @Param("types") types: Collection<AlarmType>,
    ): List<EventAlarmUser>

    @Modifying
    fun deleteByUserId(userId: Long)

    @Modifying
    fun deleteByUserIdAndIsRead(userId: Long, isRead: Boolean)
}

data class UserJobPostingKey(val userId: Long, val jobPostingId: Long)

interface EventAlarmUser {
    val eventId: Long
    val userId: Long
}
