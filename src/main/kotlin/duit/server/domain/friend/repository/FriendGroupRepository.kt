package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.entity.FriendGroupMember
import duit.server.domain.friend.entity.FriendGroupMemberId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface FriendGroupRepository : JpaRepository<FriendGroup, Long> {

    @Query("SELECT g FROM FriendGroup g WHERE g.user.id = :userId ORDER BY g.id")
    fun findAllByOwner(@Param("userId") userId: Long): List<FriendGroup>

    @Query("SELECT g FROM FriendGroup g WHERE g.id = :groupId AND g.user.id = :userId")
    fun findByOwner(@Param("userId") userId: Long, @Param("groupId") groupId: Long): FriendGroup?

    /** 같은 모임의 그룹들. [userIds] 가 가진 것만 준다 */
    @Query("SELECT g FROM FriendGroup g WHERE g.gatheringId = :gatheringId AND g.user.id IN :userIds")
    fun findAllByGathering(@Param("gatheringId") gatheringId: Long, @Param("userIds") userIds: Collection<Long>): List<FriendGroup>

    /** 같은 모임에 있는 내 친구들이 정한 시작일 (이른 날부터) */
    @Query(
        "SELECT new duit.server.domain.friend.repository.StartDateRow(mine.id, f.id, theirs.startOn) " +
            "FROM FriendGroup mine JOIN FriendGroup theirs ON theirs.gatheringId = mine.gatheringId " +
            "JOIN Friendship f ON f.user.id = mine.user.id AND f.friend.id = theirs.user.id " +
            "WHERE mine.user.id = :userId AND theirs.startOn IS NOT NULL ORDER BY theirs.startOn, f.id"
    )
    fun findStartDates(@Param("userId") userId: Long): List<StartDateRow>

    @Query("SELECT COUNT(g) FROM FriendGroup g WHERE g.user.id = :userId")
    fun countByOwner(@Param("userId") userId: Long): Long

    @Modifying
    @Query("DELETE FROM FriendGroup g WHERE g.id = :groupId AND g.user.id = :userId")
    fun deleteByOwner(@Param("userId") userId: Long, @Param("groupId") groupId: Long)
}

data class StartDateRow(val groupId: Long, val friendId: Long, val startOn: LocalDate)

interface FriendGroupMemberRepository : JpaRepository<FriendGroupMember, FriendGroupMemberId> {

    @Query("SELECT m.id FROM FriendGroupMember m WHERE m.group.user.id = :userId ORDER BY m.id.friendshipId")
    fun findIdsByOwner(@Param("userId") userId: Long): List<FriendGroupMemberId>

    @Query("SELECT m.id.friendshipId FROM FriendGroupMember m WHERE m.id.groupId = :groupId")
    fun findFriendIds(@Param("groupId") groupId: Long): List<Long>

    /** 이미 들어 있는 친구는 그대로 둔다. 내 친구인지 확인한 번호만 넘긴다 */
    @Modifying
    @Query(
        "INSERT INTO friend_group_members (group_id, friendship_id) " +
            "SELECT :groupId, f.id FROM friendships f WHERE f.id IN (:friendIds) ON DUPLICATE KEY UPDATE group_id = group_id",
        nativeQuery = true,
    )
    fun addAll(@Param("groupId") groupId: Long, @Param("friendIds") friendIds: Collection<Long>)

    @Modifying
    @Query("DELETE FROM FriendGroupMember m WHERE m.id.groupId = :groupId AND m.id.friendshipId IN :friendIds")
    fun removeAll(@Param("groupId") groupId: Long, @Param("friendIds") friendIds: Collection<Long>)
}
