package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.tidied
import duit.server.domain.friend.dto.FriendGroupRequest
import duit.server.domain.friend.dto.FriendGroupResponse
import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.repository.FriendGroupMemberRepository
import duit.server.domain.friend.repository.FriendGroupRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** 친구 그룹. 이름과 누가 들어 있는지는 만든 사람만 안다 */
@Service
@Transactional(readOnly = true)
class FriendGroupService(
    private val friendGroupRepository: FriendGroupRepository,
    private val friendGroupMemberRepository: FriendGroupMemberRepository,
    private val friendshipRepository: FriendshipRepository,
    private val peopleTransaction: PeopleTransaction,
    private val userRepository: UserRepository,
    private val securityUtil: SecurityUtil,
) {

    fun getGroups(): List<FriendGroupResponse> {
        val userId = securityUtil.getCurrentUserId()
        val groups = friendGroupRepository.findAllByOwner(userId)
        if (groups.isEmpty()) return emptyList()
        val friendIds = friendGroupMemberRepository.findIdsByOwner(userId).groupBy({ it.groupId }, { it.friendshipId })
        return groups.map { FriendGroupResponse.from(it, friendIds[it.id].orEmpty()) }
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    fun create(request: FriendGroupRequest): FriendGroupResponse = locked { userId ->
        check(friendGroupRepository.countByOwner(userId) < MAX_GROUPS) { "그룹은 ${MAX_GROUPS}개까지 만들 수 있습니다" }
        val group = friendGroupRepository.save(FriendGroup(user = userRepository.getReferenceById(userId), name = nameOf(request)))
        FriendGroupResponse.from(group, replaceFriends(userId, group.id!!, request.friendIds))
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    fun update(groupId: Long, request: FriendGroupRequest): FriendGroupResponse = locked { userId ->
        val group = friendGroupRepository.findByOwner(userId, groupId) ?: throw EntityNotFoundException("그룹을 찾을 수 없습니다")
        group.name = nameOf(request)
        FriendGroupResponse.from(group, replaceFriends(userId, groupId, request.friendIds))
    }

    /** 그룹만 지운다. 들어 있던 친구는 그대로 친구다. 이미 지웠으면 그대로 끝낸다 */
    @Transactional
    fun delete(groupId: Long) = friendGroupRepository.deleteByOwner(securityUtil.getCurrentUserId(), groupId)

    /** 그룹에 있을 친구를 [friendIds] 로 맞춘다. 내 친구가 아닌 번호는 건너뛴다 */
    private fun replaceFriends(userId: Long, groupId: Long, friendIds: Set<Long>): List<Long> {
        val next = if (friendIds.isEmpty()) emptyList() else friendshipRepository.findExistingIds(userId, friendIds).sorted()
        val current = friendGroupMemberRepository.findFriendIds(groupId)
        // 모두 지우고 다시 넣지 않는다. 빈 그룹을 함께 고치는 요청끼리 인덱스의 빈자리를 잠근 채 서로를 기다린다
        (current - next.toSet()).takeIf { it.isNotEmpty() }?.let { friendGroupMemberRepository.removeAll(groupId, it) }
        (next - current.toSet()).takeIf { it.isNotEmpty() }?.let { friendGroupMemberRepository.addAll(groupId, it) }
        return next
    }

    /** 고치는 사이에 친구가 끊기거나 다른 기기에서 같은 그룹을 고치지 않게 나를 잠근다 */
    private fun <T> locked(action: (Long) -> T): T {
        val userId = securityUtil.getCurrentUserId()
        return peopleTransaction.run(listOf(userId)) { action(userId) }
    }

    private fun nameOf(request: FriendGroupRequest): String =
        request.name.tidied().also { require(it.isNotEmpty()) { "그룹 이름을 적어 주세요" } }

    companion object {
        const val MAX_GROUPS = 100
    }
}
