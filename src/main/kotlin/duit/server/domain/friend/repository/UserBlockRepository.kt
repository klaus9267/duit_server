package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.UserBlock
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface UserBlockRepository : JpaRepository<UserBlock, Long> {

    @Query("SELECT COUNT(b) > 0 FROM UserBlock b WHERE b.user.id = :userId AND b.blocked.id = :otherId")
    fun hasBlocked(@Param("userId") userId: Long, @Param("otherId") otherId: Long): Boolean

    /** [userIds] 끼리 차단한 것 */
    @Query(
        "SELECT new duit.server.domain.friend.repository.UserBlockPair(b.user.id, b.blocked.id) FROM UserBlock b " +
            "WHERE b.user.id IN :userIds AND b.blocked.id IN :userIds"
    )
    fun findAllAmong(@Param("userIds") userIds: Collection<Long>): List<UserBlockPair>

    @Query(
        "SELECT new duit.server.domain.friend.repository.UserBlockRow(b.id, COALESCE(p.name, u.nickname), b.createdAt) " +
            "FROM UserBlock b JOIN b.blocked u LEFT JOIN PublicProfile p ON p.userId = u.id " +
            "WHERE b.user.id = :userId ORDER BY b.id DESC"
    )
    fun findBlocks(@Param("userId") userId: Long): List<UserBlockRow>

    @Modifying
    @Query("DELETE FROM UserBlock b WHERE b.id = :blockId AND b.user.id = :userId")
    fun deleteByOwner(@Param("userId") userId: Long, @Param("blockId") blockId: Long)
}

data class UserBlockRow(val id: Long, val name: String, val blockedAt: LocalDateTime)

data class UserBlockPair(val userId: Long, val blockedId: Long)
