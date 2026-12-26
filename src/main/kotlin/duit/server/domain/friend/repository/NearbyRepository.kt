package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.NearbyPerson
import duit.server.domain.friend.entity.NearbyPress
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface NearbyPersonRepository : JpaRepository<NearbyPerson, Long> {

    /** 화면이 켜져 있다고 적는다. [codeOlderThan] 보다 먼저 받은 번호면 [newCode] 로 바꾸고 앞의 번호를 남긴다 */
    @Modifying
    @Query(
        """
        INSERT INTO nearby_people (user_id, code, code_issued_at, seen_at) VALUES (:userId, :newCode, :now, :now)
        ON DUPLICATE KEY UPDATE
            previous_code = CASE WHEN code_issued_at < :codeOlderThan THEN code ELSE previous_code END,
            code = CASE WHEN code_issued_at < :codeOlderThan THEN :newCode ELSE code END,
            code_issued_at = CASE WHEN code_issued_at < :codeOlderThan THEN :now ELSE code_issued_at END,
            seen_at = :now
        """,
        nativeQuery = true,
    )
    fun appear(
        @Param("userId") userId: Long,
        @Param("newCode") newCode: String,
        @Param("codeOlderThan") codeOlderThan: LocalDateTime,
        @Param("now") now: LocalDateTime,
    )

    @Query("SELECT p.code FROM NearbyPerson p WHERE p.user.id = :userId")
    fun findCode(@Param("userId") userId: Long): String?

    /** [codes] 를 알리는 사람 가운데 [since] 뒤에도 화면을 켜 둔 사람 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.NearbyPersonRow(p.id, p.user.id, p.code, p.previousCode) FROM NearbyPerson p " +
            "WHERE p.seenAt > :since AND (p.code IN :codes OR p.previousCode IN :codes) ORDER BY p.id"
    )
    fun findAllByCodes(@Param("codes") codes: Collection<String>, @Param("since") since: LocalDateTime): List<NearbyPersonRow>

    @Modifying
    @Query("DELETE FROM NearbyPerson p WHERE p.user.id = :userId")
    fun deleteByUser(@Param("userId") userId: Long)

    @Modifying
    @Query("DELETE FROM NearbyPerson p WHERE p.seenAt < :before")
    fun deleteStale(@Param("before") before: LocalDateTime): Int
}

data class NearbyPersonRow(val id: Long, val userId: Long, val code: String, val previousCode: String?)

interface NearbyPressRepository : JpaRepository<NearbyPress, Long> {

    @Query("SELECT p FROM NearbyPress p WHERE p.user.id = :userId AND p.target.id = :targetId")
    fun findByPair(@Param("userId") userId: Long, @Param("targetId") targetId: Long): NearbyPress?

    /** [userId] 가 누르거나 [userId] 를 누른 것 가운데 [since] 뒤의 것 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.NearbyPressRow(p.id, p.user.id, p.target.id) FROM NearbyPress p " +
            "WHERE (p.user.id = :userId OR p.target.id = :userId) AND p.pressedAt > :since"
    )
    fun findAllAround(@Param("userId") userId: Long, @Param("since") since: LocalDateTime): List<NearbyPressRow>

    @Query("SELECT p.id FROM NearbyPress p WHERE p.user.id = :userId")
    fun findIdsByUser(@Param("userId") userId: Long): List<Long>

    @Modifying
    @Query("DELETE FROM NearbyPress p WHERE p.pressedAt < :before")
    fun deleteStale(@Param("before") before: LocalDateTime): Int
}

data class NearbyPressRow(val id: Long, val userId: Long, val targetId: Long)
