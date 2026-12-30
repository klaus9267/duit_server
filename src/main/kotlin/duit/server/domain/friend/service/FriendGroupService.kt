package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.tidied
import duit.server.domain.friend.dto.FriendGroupRequest
import duit.server.domain.friend.dto.FriendGroupResponse
import duit.server.domain.friend.dto.StartDateRequest
import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.entity.FriendGroupMemberId
import duit.server.domain.friend.repository.FriendBatchRepository
import duit.server.domain.friend.repository.FriendGroupMemberRepository
import duit.server.domain.friend.repository.FriendGroupRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

/** 친구 그룹. 이름과 누가 들어 있는지는 만든 사람만 안다 */
@Service
@Transactional(readOnly = true)
class FriendGroupService(
    private val friendGroupRepository: FriendGroupRepository,
    private val friendGroupMemberRepository: FriendGroupMemberRepository,
    private val friendBatchRepository: FriendBatchRepository,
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
        val startDates = if (groups.none { it.gatheringId != null }) emptyMap()
        else friendGroupRepository.findStartDates(userId).groupBy { it.groupId }
        return groups.map { FriendGroupResponse.from(it, friendIds[it.id].orEmpty(), startDates[it.id].orEmpty()) }
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    fun create(request: FriendGroupRequest): FriendGroupResponse = locked { userId ->
        check(friendGroupRepository.countByOwner(userId) < MAX_GROUPS) { "그룹은 ${MAX_GROUPS}개까지 만들 수 있습니다" }
        val group = friendGroupRepository.save(FriendGroup(user = userRepository.getReferenceById(userId), name = nameOf(request)))
        FriendGroupResponse.from(group, replaceFriends(userId, group.id!!, request.friendIds), startDates = emptyList())
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    fun update(groupId: Long, request: FriendGroupRequest): FriendGroupResponse = locked { userId ->
        val group = findGroup(userId, groupId)
        group.name = nameOf(request)
        val startDates = friendGroupRepository.findStartDates(userId).filter { it.groupId == groupId }
        FriendGroupResponse.from(group, replaceFriends(userId, groupId, request.friendIds), startDates)
    }

    /** 방에서 함께 친구가 된 모임에 내 시작일을 보여 준다. 그 모임에 있는 내 친구에게만 보인다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun updateStartDate(groupId: Long, request: StartDateRequest, today: LocalDate = LocalDate.now()) = locked { userId ->
        require(request.startOn == null || request.startOn in today.minusYears(1)..today.plusYears(3)) { "시작일을 다시 확인해 주세요" }
        val group = findGroup(userId, groupId)
        check(group.gatheringId != null) { "방에서 함께 친구가 된 그룹에서만 시작일을 보여 줄 수 있습니다" }
        group.startOn = request.startOn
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
        friendBatchRepository.insertGroupMembers((next - current.toSet()).map { FriendGroupMemberId(groupId, it) })
        return next
    }

    private fun findGroup(userId: Long, groupId: Long): FriendGroup =
        friendGroupRepository.findByOwner(userId, groupId) ?: throw EntityNotFoundException("그룹을 찾을 수 없습니다")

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
