package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.FriendRequest
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/** [since] 뒤에 보낸 요청만 살아 있다 */
interface FriendRequestRepository : JpaRepository<FriendRequest, Long> {

    @Query("SELECT r FROM FriendRequest r WHERE r.requester.id = :requesterId AND r.receiver.id = :receiverId")
    fun findByPair(@Param("requesterId") requesterId: Long, @Param("receiverId") receiverId: Long): FriendRequest?

    /** 받고 아직 답하지 않은 요청 (최근 것부터) */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendRequestRow(r.id, COALESCE(p.name, u.nickname), r.requestedAt) " +
            "FROM FriendRequest r JOIN r.requester u LEFT JOIN PublicProfile p ON p.userId = u.id " +
            "WHERE r.receiver.id = :userId AND r.cancelled = FALSE AND r.declinedAt IS NULL AND r.requestedAt > :since " +
            "ORDER BY r.requestedAt DESC"
    )
    fun findReceived(@Param("userId") userId: Long, @Param("since") since: LocalDateTime): List<FriendRequestRow>

    /** 보내고 답을 기다리는 요청 (최근 것부터). 거절된 것도 준다 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendRequestRow(r.id, COALESCE(p.name, u.nickname), r.requestedAt) " +
            "FROM FriendRequest r JOIN r.receiver u LEFT JOIN PublicProfile p ON p.userId = u.id " +
            "WHERE r.requester.id = :userId AND r.cancelled = FALSE AND r.requestedAt > :since ORDER BY r.requestedAt DESC"
    )
    fun findSent(@Param("userId") userId: Long, @Param("since") since: LocalDateTime): List<FriendRequestRow>

    /** [otherIds] 에게 보내고 답을 기다리는 요청. 거절된 것도 준다 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendRequestPairRow(r.id, r.requester.id, r.receiver.id) FROM FriendRequest r " +
            "WHERE r.requester.id = :userId AND r.receiver.id IN :otherIds AND r.cancelled = FALSE AND r.requestedAt > :since"
    )
    fun findSentTo(
        @Param("userId") userId: Long,
        @Param("otherIds") otherIds: Collection<Long>,
        @Param("since") since: LocalDateTime,
    ): List<FriendRequestPairRow>

    @Query(
        "SELECT COUNT(r) FROM FriendRequest r " +
            "WHERE r.receiver.id = :userId AND r.cancelled = FALSE AND r.declinedAt IS NULL AND r.requestedAt > :since"
    )
    fun countReceived(@Param("userId") userId: Long, @Param("since") since: LocalDateTime): Long

    @Query("SELECT COUNT(r) FROM FriendRequest r WHERE r.requester.id = :userId AND r.cancelled = FALSE AND r.requestedAt > :since")
    fun countSent(@Param("userId") userId: Long, @Param("since") since: LocalDateTime): Long

    /** 이 요청의 두 사람. [userId] 가 보냈거나 받은 것이 아니면 null */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendRequestPair(r.requester.id, r.receiver.id) FROM FriendRequest r " +
            "WHERE r.id = :requestId AND (r.requester.id = :userId OR r.receiver.id = :userId)"
    )
    fun findPair(@Param("userId") userId: Long, @Param("requestId") requestId: Long): FriendRequestPair?

    /** 두 사람이 서로에게 보낸 요청 */
    @Query(
        "SELECT r.id FROM FriendRequest r WHERE (r.requester.id = :userId AND r.receiver.id = :otherId) " +
            "OR (r.requester.id = :otherId AND r.receiver.id = :userId)"
    )
    fun findPairIds(@Param("userId") userId: Long, @Param("otherId") otherId: Long): List<Long>

    /** [userIds] 끼리 주고받은 요청 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendRequestPairRow(r.id, r.requester.id, r.receiver.id) FROM FriendRequest r " +
            "WHERE r.requester.id IN :userIds AND r.receiver.id IN :userIds"
    )
    fun findAllAmong(@Param("userIds") userIds: Collection<Long>): List<FriendRequestPairRow>

    /** 거절한 지 얼마 되지 않은 행은 다시 보낸 요청을 가리려고 남긴다 */
    @Modifying
    @Query("DELETE FROM FriendRequest r WHERE r.requestedAt < :before AND (r.declinedAt IS NULL OR r.declinedAt < :before)")
    fun deleteExpired(@Param("before") before: LocalDateTime): Int
}

/** [name] 은 상대의 보이는 이름 */
data class FriendRequestRow(val id: Long, val name: String, val requestedAt: LocalDateTime)

data class FriendRequestPair(val requesterId: Long, val receiverId: Long)

data class FriendRequestPairRow(val id: Long, val requesterId: Long, val receiverId: Long)
