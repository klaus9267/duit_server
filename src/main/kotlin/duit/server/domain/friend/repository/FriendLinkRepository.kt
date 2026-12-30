package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.FriendLink
import duit.server.domain.friend.entity.FriendLinkKind
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface FriendLinkRepository : JpaRepository<FriendLink, Long> {

    fun findByToken(token: String): FriendLink?

    /** 닫힌 링크여도 준다. 이미 친구가 된 사람이 다시 누른 것일 수 있다 */
    @Query("SELECT l.user.id FROM FriendLink l WHERE l.token = :token")
    fun findOwnerId(@Param("token") token: String): Long?

    @Query(
        "SELECT l FROM FriendLink l WHERE l.user.id = :userId AND l.kind IN :kinds " +
            "AND l.closedAt IS NULL AND l.expiresAt > :now ORDER BY l.id DESC"
    )
    fun findOpen(
        @Param("userId") userId: Long,
        @Param("kinds") kinds: Collection<FriendLinkKind>,
        @Param("now") now: LocalDateTime,
        limit: Limit,
    ): List<FriendLink>

    @Query("SELECT l FROM FriendLink l WHERE l.id = :linkId AND l.user.id = :userId")
    fun findByOwner(@Param("userId") userId: Long, @Param("linkId") linkId: Long): FriendLink?

    @Modifying
    @Query("DELETE FROM FriendLink l WHERE l.expiresAt < :before")
    fun deleteExpired(@Param("before") before: LocalDateTime): Int
}
