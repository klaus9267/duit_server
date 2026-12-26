package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.FriendRoom
import duit.server.domain.friend.entity.FriendRoomMember
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface FriendRoomRepository : JpaRepository<FriendRoom, Long> {

    fun findByToken(token: String): FriendRoom?

    @Query("SELECT r.host.id FROM FriendRoom r WHERE r.token = :token")
    fun findHostId(@Param("token") token: String): Long?

    @Query("SELECT r.host.id FROM FriendRoom r WHERE r.id = :roomId")
    fun findHostId(@Param("roomId") roomId: Long): Long?

    /** 나중에 연 방부터 */
    @Query("SELECT r FROM FriendRoom r WHERE r.expiresAt > :now AND r.closedAt IS NULL AND r.code = :code ORDER BY r.id DESC")
    fun findOpenByCode(@Param("code") code: String, @Param("now") now: LocalDateTime, limit: Limit): List<FriendRoom>

    @Query("SELECT r.code FROM FriendRoom r WHERE r.expiresAt > :now AND r.closedAt IS NULL")
    fun findOpenCodes(@Param("now") now: LocalDateTime): Set<String>

    @Query("SELECT r FROM FriendRoom r WHERE r.expiresAt > :now AND r.closedAt IS NULL AND r.host.id IN :hostIds ORDER BY r.id")
    fun findOpenByHosts(@Param("hostIds") hostIds: Collection<Long>, @Param("now") now: LocalDateTime): List<FriendRoom>

    @Modifying
    @Query("DELETE FROM FriendRoom r WHERE r.expiresAt < :before")
    fun deleteExpired(@Param("before") before: LocalDateTime): Int
}

interface FriendRoomMemberRepository : JpaRepository<FriendRoomMember, Long> {

    /** 들어온 순서. 연 사람이 처음이다 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.FriendRoomMemberRow(m.id, m.room.id, m.user.id) " +
            "FROM FriendRoomMember m WHERE m.room.id IN :roomIds ORDER BY m.id"
    )
    fun findMembers(@Param("roomIds") roomIds: Collection<Long>): List<FriendRoomMemberRow>
}

data class FriendRoomMemberRow(val id: Long, val roomId: Long, val userId: Long)
