package duit.server.domain.friend.repository

import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.entity.FriendGroupMember
import duit.server.domain.friend.entity.FriendGroupMemberId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface FriendGroupRepository : JpaRepository<FriendGroup, Long> {

    @Query("SELECT g FROM FriendGroup g WHERE g.user.id = :userId ORDER BY g.id")
    fun findAllByOwner(@Param("userId") userId: Long): List<FriendGroup>

    @Query("SELECT g FROM FriendGroup g WHERE g.id = :groupId AND g.user.id = :userId")
    fun findByOwner(@Param("userId") userId: Long, @Param("groupId") groupId: Long): FriendGroup?

    @Query("SELECT COUNT(g) FROM FriendGroup g WHERE g.user.id = :userId")
    fun countByOwner(@Param("userId") userId: Long): Long

    @Modifying
    @Query("DELETE FROM FriendGroup g WHERE g.id = :groupId AND g.user.id = :userId")
    fun deleteByOwner(@Param("userId") userId: Long, @Param("groupId") groupId: Long)
}

interface FriendGroupMemberRepository : JpaRepository<FriendGroupMember, FriendGroupMemberId> {

    @Query("SELECT m.id FROM FriendGroupMember m WHERE m.group.user.id = :userId ORDER BY m.id.friendshipId")
    fun findIdsByOwner(@Param("userId") userId: Long): List<FriendGroupMemberId>

    @Query("SELECT m.id.friendshipId FROM FriendGroupMember m WHERE m.id.groupId = :groupId")
    fun findFriendIds(@Param("groupId") groupId: Long): List<Long>

    /** 내 친구인지 확인한 번호만 넘긴다 */
    @Modifying
    @Query(
        "INSERT INTO friend_group_members (group_id, friendship_id) " +
            "SELECT :groupId, f.id FROM friendships f WHERE f.id IN (:friendIds)",
        nativeQuery = true,
    )
    fun addAll(@Param("groupId") groupId: Long, @Param("friendIds") friendIds: Collection<Long>)

    @Modifying
    @Query("DELETE FROM FriendGroupMember m WHERE m.id.groupId = :groupId AND m.id.friendshipId IN :friendIds")
    fun removeAll(@Param("groupId") groupId: Long, @Param("friendIds") friendIds: Collection<Long>)
}
