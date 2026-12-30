package duit.server.domain.wake.repository

import duit.server.domain.wake.WakeAlarmDocuments
import duit.server.domain.wake.entity.WakePhone
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

/** 폰 `p` 가 알람을 맡긴 뒤에 바뀐 것 가운데 [from]~[to] 의 알람에 영향을 주는 것이 있다. 문서의 키는 글자로 적은 날짜다 */
private const val UNCONFIRMED = """
    (EXISTS (SELECT 1 FROM DutyDay d
             WHERE d.id.userId = p.userId AND d.stamp.revision > p.confirmedRevision AND d.id.dutyDate BETWEEN :from AND :to)
     OR EXISTS (SELECT 1 FROM DutyType t WHERE t.id.userId = p.userId AND t.stamp.revision > p.confirmedRevision)
     OR EXISTS (SELECT 1 FROM SyncDocument s
                WHERE s.id.userId = p.userId AND s.stamp.revision > p.confirmedRevision
                    AND (s.id.collection = '${WakeAlarmDocuments.SETTINGS}'
                        OR (s.id.collection = '${WakeAlarmDocuments.DAYS}' AND s.id.itemKey BETWEEN :fromKey AND :toKey))))
"""

interface WakePhoneRepository : JpaRepository<WakePhone, Long> {

    /**
     * 행이 없으면 만들고, 있으면 잠그기만 한다. 알람을 맡기는 트랜잭션은 이 문장으로 시작한다.
     * 까닭은 [duit.server.domain.sync.repository.SyncStateRepository.insertIfAbsent] 와 같다
     */
    @Modifying
    @Query(
        """
        INSERT INTO wake_phones (user_id, login_device_id, session_no, confirmed_revision, confirmed_at, reminder_count)
        VALUES (:userId, :deviceId, :sessionNo, 0, :now, 0)
        ON DUPLICATE KEY UPDATE reminder_count = reminder_count
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        @Param("userId") userId: Long,
        @Param("deviceId") deviceId: Long,
        @Param("sessionNo") sessionNo: Int,
        @Param("now") now: LocalDateTime,
    )

    /** 행이 있는 것을 확인하고 부른다. 없는 행을 잠그면 다른 사람의 insert 까지 막는다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM WakePhone p WHERE p.userId = :userId")
    fun findForUpdate(@Param("userId") userId: Long): WakePhone?

    /** 로그아웃한 폰이면 null */
    @Query("SELECT p FROM WakePhone p JOIN FETCH p.loginDevice device WHERE p.userId = :userId AND device.sessionNo = p.sessionNo")
    fun findSignedIn(@Param("userId") userId: Long): WakePhone?

    /** 폰이 모르는 변경이 있는지 */
    @Query("SELECT COUNT(p) > 0 FROM WakePhone p WHERE p.userId = :userId AND $UNCONFIRMED")
    fun isUnconfirmed(
        @Param("userId") userId: Long,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
        @Param("fromKey") fromKey: String = from.toString(),
        @Param("toKey") toKey: String = to.toString(),
    ): Boolean

    /** 모르는 변경이 있는 폰. 로그아웃한 폰, [today] 에 이미 알린 폰, 잇따라 [maxReminders] 번 알린 폰은 빠진다 */
    @Query(
        """
        SELECT new duit.server.domain.wake.repository.UnconfirmedPhone(p.userId, p.confirmedRevision)
        FROM WakePhone p JOIN p.loginDevice device
        WHERE device.sessionNo = p.sessionNo AND p.reminderCount < :maxReminders
            AND (p.remindedOn IS NULL OR p.remindedOn < :today) AND $UNCONFIRMED
        ORDER BY p.userId
        """
    )
    fun findUnconfirmed(
        @Param("today") today: LocalDate,
        @Param("maxReminders") maxReminders: Int,
        @Param("from") from: LocalDate,
        @Param("to") to: LocalDate,
        @Param("fromKey") fromKey: String = from.toString(),
        @Param("toKey") toKey: String = to.toString(),
    ): List<UnconfirmedPhone>
}

data class UnconfirmedPhone(val userId: Long, val confirmedRevision: Long)
