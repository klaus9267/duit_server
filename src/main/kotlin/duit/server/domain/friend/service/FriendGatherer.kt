package duit.server.domain.friend.service

import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.entity.FriendGroupMemberId
import duit.server.domain.friend.repository.FriendBatchRepository
import duit.server.domain.friend.repository.FriendGroupRepository
import duit.server.domain.user.repository.UserRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 한자리에 모인 사람을 모두 서로 친구로 잇고, 저마다 그 친구들이 든 그룹을 만들어 준다. 그 사람들을 잠근 안에서만 부른다 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class FriendGatherer(
    private val friendConnector: FriendConnector,
    private val friendGroupRepository: FriendGroupRepository,
    private val friendBatchRepository: FriendBatchRepository,
    private val userRepository: UserRepository,
) {

    /** 이미 이 모임의 그룹이 있는 사람은 그 그룹에 더한다 */
    fun gather(userIds: Collection<Long>, gatheringId: Long, name: String, now: LocalDateTime) {
        val friendIds = friendConnector.connectAll(userIds, now).groupBy({ it.userId }, { it.friendId })
        val groups = friendGroupRepository.findAllByGathering(gatheringId, userIds).associateBy { it.user.id!! }
        val members = userIds.flatMap { userId ->
            val group = groups[userId] ?: friendGroupRepository.save(
                FriendGroup(user = userRepository.getReferenceById(userId), name = name, gatheringId = gatheringId)
            )
            friendIds[userId].orEmpty().map { FriendGroupMemberId(group.id!!, it) }
        }
        friendBatchRepository.insertGroupMembers(members)
    }
}
