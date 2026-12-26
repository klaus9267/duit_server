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
    // 알림함
    // ─────────────────────────────────────────────────────────────────────

    /**
     * 알림함 한 쪽. [types] 는 요청한 앱이 그릴 수 있는 종류다 (앱은 모르는 종류를 받으면 업데이트 안내를 띄운다).
     * @param saysTomorrow 행사의 모집 시작·마감을 늘 "내일" 이라고 적는 앱이면 true. 마감 하루 전에 올린 것만 줘서 그 말이 틀리지 않게 한다.
     *   글([Alarm.title])이 없는 알람은 모두 하루 전에 올리던 때의 것이라 그대로 준다
     */
    @EntityGraph(attributePaths = ["event", "event.view", "jobPosting", "jobPosting.company", "volunteerProgram", "volunteerProgram.organization"])
    @Query(
        """
        SELECT a FROM Alarm a
        WHERE a.user.id = :userId AND a.type IN :types AND (:isRead IS NULL OR a.isRead = :isRead)
          AND (:saysTomorrow = FALSE OR a.title IS NULL
            OR a.type NOT IN (duit.server.domain.alarm.entity.AlarmType.RECRUITMENT_START, duit.server.domain.alarm.entity.AlarmType.RECRUITMENT_END)
            OR (a.type = duit.server.domain.alarm.entity.AlarmType.RECRUITMENT_END AND EXISTS (
              SELECT 1 FROM Event e
              WHERE e.id = a.event.id AND CAST(e.recruitmentEndAt AS LocalDate) = CAST(a.createdAt AS LocalDate) + 1 day
            )))
        """
    )
    fun findInbox(
        @Param("userId") userId: Long,
        @Param("types") types: Collection<AlarmType>,
        @Param("isRead") isRead: Boolean?,
        @Param("saysTomorrow") saysTomorrow: Boolean,
        pageable: Pageable,
    ): Page<Alarm>

    @EntityGraph(attributePaths = ["event", "jobPosting", "jobPosting.company"])
    fun findByUserIdAndId(userId: Long, id: Long): Alarm?

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE Alarm a SET a.isRead = true WHERE a.user.id = :userId AND a.isRead = false")
    fun markAllAsRead(@Param("userId") userId: Long): Int

    // ─────────────────────────────────────────────────────────────────────
    // 북마크 알람 — 한 사용자에게 같은 대상의 같은 종류 알람은 한 행. 있던 알람을 찾아 다시 올린다.
    // 사용자까지 IN 으로 걸지 않는다: 사용자와 대상을 짝지은 범위가 너무 많아지면 MySQL 이 인덱스를 버리고 표를 모두 읽는다
    // ─────────────────────────────────────────────────────────────────────
    @Query(
        "SELECT new duit.server.domain.alarm.repository.RaisedAlarm(a.id, a.user.id, a.type, a.event.id, a.createdAt) " +
            "FROM Alarm a WHERE a.event.id IN :eventIds AND a.type IN :types"
    )
    fun findRaisedByEventIdIn(
        @Param("eventIds") eventIds: Collection<Long>,
        @Param("types") types: Collection<AlarmType>,
    ): List<RaisedAlarm>

    @Query(
        "SELECT new duit.server.domain.alarm.repository.RaisedAlarm(a.id, a.user.id, a.type, a.jobPosting.id, a.createdAt) " +
            "FROM Alarm a WHERE a.jobPosting.id IN :jobPostingIds AND a.type IN :types"
    )
    fun findRaisedByJobPostingIdIn(
        @Param("jobPostingIds") jobPostingIds: Collection<Long>,
        @Param("types") types: Collection<AlarmType>,
    ): List<RaisedAlarm>

    @Query(
        "SELECT new duit.server.domain.alarm.repository.RaisedAlarm(a.id, a.user.id, a.type, a.volunteerProgram.id, a.createdAt) " +
            "FROM Alarm a WHERE a.volunteerProgram.id IN :programIds AND a.type IN :types"
    )
    fun findRaisedByVolunteerProgramIdIn(
        @Param("programIds") programIds: Collection<Long>,
        @Param("types") types: Collection<AlarmType>,
    ): List<RaisedAlarm>

    @Query("SELECT a FROM Alarm a WHERE a.event.id = :eventId AND a.type = :type")
    fun findAllByEventIdAndType(@Param("eventId") eventId: Long, @Param("type") type: AlarmType): List<Alarm>

    @Query("SELECT a FROM Alarm a WHERE a.jobPosting.id IN :jobPostingIds AND a.type = :type")
    fun findAllByJobPostingIdInAndType(
        @Param("jobPostingIds") jobPostingIds: Collection<Long>,
        @Param("type") type: AlarmType,
    ): List<Alarm>

    @Query("SELECT a FROM Alarm a WHERE a.user.id = :userId AND a.jobPosting.id IN :jobPostingIds AND a.type = :type")
    fun findAllByUserIdAndJobPostingIdInAndType(
        @Param("userId") userId: Long,
        @Param("jobPostingIds") jobPostingIds: Collection<Long>,
        @Param("type") type: AlarmType,
    ): List<Alarm>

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

/** 이미 올린 알람. [targetId] 는 행사·채용공고·봉사 카드 중 물어본 대상의 ID 다 */
data class RaisedAlarm(
    val alarmId: Long,
    val userId: Long,
    val type: AlarmType,
    val targetId: Long,
    /** 만든 때를 남기지 않은 예전 알람은 null */
    val createdAt: LocalDateTime?,
)

interface EventAlarmUser {
    val eventId: Long
    val userId: Long
}
