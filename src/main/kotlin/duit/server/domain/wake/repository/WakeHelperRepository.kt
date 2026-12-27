package duit.server.domain.wake.repository

import duit.server.domain.wake.entity.WakeHelper
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** 부탁 `h` 의 두 사람이 이제 친구도 같은 병동 사람도 아니다. 부탁받은 사람이 탈퇴했어도 그렇다 */
private const val STRANGERS = """
    NOT EXISTS (SELECT 1 FROM Friendship f WHERE f.user.id = h.user.id AND f.friend.id = h.helper.id)
    AND NOT EXISTS (SELECT 1 FROM WardMember m JOIN WardMember other ON other.ward.id = m.ward.id
                    WHERE m.user.id = h.user.id AND other.user.id = h.helper.id)
"""

interface WakeHelperRepository : JpaRepository<WakeHelper, Long> {

    @Query("SELECT h FROM WakeHelper h WHERE h.user.id = :userId AND h.helper.id = :helperId")
    fun findByPair(@Param("userId") userId: Long, @Param("helperId") helperId: Long): WakeHelper?

    /** [userId] 가 지금 부탁해 둔 것 */
    @Query("SELECT h FROM WakeHelper h WHERE h.user.id = :userId AND h.releasedAt IS NULL")
    fun findChosen(@Param("userId") userId: Long): WakeHelper?

    /** [helperId] 가 받고 거절하지 않은 부탁 (최근 것부터) */
    @Query("SELECT h FROM WakeHelper h WHERE h.helper.id = :helperId AND h.releasedAt IS NULL AND h.declinedAt IS NULL ORDER BY h.requestedAt DESC, h.id DESC")
    fun findAsked(@Param("helperId") helperId: Long): List<WakeHelper>

    /** 이 부탁을 한 사람. [helperId] 가 받은 부탁이 아니면 null */
    @Query("SELECT h.user.id FROM WakeHelper h WHERE h.id = :requestId AND h.helper.id = :helperId")
    fun findRequesterId(@Param("helperId") helperId: Long, @Param("requestId") requestId: Long): Long?

    /** 깨워 주기로 했지만 이제 알릴 수 없는 부탁. 모르는 사이가 됐거나, 한쪽이 차단했거나, 상대가 탈퇴했다 */
    @Query(
        """
        SELECT new duit.server.domain.wake.repository.LostHelper(h.id, h.user.id, h.helper.id) FROM WakeHelper h
        WHERE h.releasedAt IS NULL AND h.acceptedAt IS NOT NULL
            AND (($STRANGERS)
                OR EXISTS (SELECT 1 FROM UserBlock b WHERE b.user.id = h.user.id AND b.blocked.id = h.helper.id)
                OR EXISTS (SELECT 1 FROM UserBlock b WHERE b.user.id = h.helper.id AND b.blocked.id = h.user.id))
        ORDER BY h.id
        """
    )
    fun findLost(): List<LostHelper>

    /** 거둔 지 오래된 부탁. 거절한 지 얼마 되지 않은 것은 다시 한 부탁을 가리려고 남긴다 */
    @Query("SELECT h.id FROM WakeHelper h WHERE h.releasedAt < :before AND (h.declinedAt IS NULL OR h.declinedAt < :before)")
    fun findReleasedIds(@Param("before") before: LocalDateTime): List<Long>

    /** 번호를 읽은 뒤에 다시 한 부탁은 남긴다 */
    @Modifying
    @Query("DELETE FROM WakeHelper h WHERE h.id IN :ids AND h.releasedAt < :before")
    fun deleteReleased(@Param("ids") ids: Collection<Long>, @Param("before") before: LocalDateTime): Int

    /** 이제 모르는 사이의 부탁. 깨워 주기로 한 것은 부탁한 사람에게 알린 뒤에 지우므로 뺀다 ([findLost]) */
    @Query("SELECT h.id FROM WakeHelper h WHERE (h.releasedAt IS NOT NULL OR h.acceptedAt IS NULL) AND $STRANGERS")
    fun findStrangerIds(): List<Long>
}

/** [helperId] 는 그 사람이 탈퇴했으면 null */
data class LostHelper(val id: Long, val userId: Long, val helperId: Long?)
