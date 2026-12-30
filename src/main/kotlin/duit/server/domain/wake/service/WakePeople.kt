package duit.server.domain.wake.service

import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.profile.service.PublicProfileService
import duit.server.domain.ward.repository.WardMemberRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** 깨워 달라고 부탁하거나 같이 일어날 수 있는 사이인지 본다. 친구이거나 같은 병동 사람이어야 한다 */
@Component
@Transactional(readOnly = true)
class WakePeople(
    private val friendshipRepository: FriendshipRepository,
    private val wardMemberRepository: WardMemberRepository,
    private val userBlockRepository: UserBlockRepository,
    private val publicProfileService: PublicProfileService,
) {

    /** @return [userId] 가 친구 번호나 병동 사람 번호로 가리킨 사람의 회원 번호 */
    fun find(userId: Long, friendId: Long?, wardMemberId: Long?): Long {
        require((friendId == null) != (wardMemberId == null)) { "사람을 가리키는 번호를 하나만 보내 주세요" }
        val otherId = friendId?.let { friendshipRepository.findFriendUserId(userId, it) }
            ?: wardMemberId?.let { wardMemberRepository.findColleagueId(userId, it) }
            ?: throw EntityNotFoundException("이미 친구나 같은 병동 사람이 아닙니다")
        require(otherId != userId) { "나를 고를 수는 없습니다" }
        return otherId
    }

    /** [otherIds] 가운데 [userId] 와 아는 사이이고 어느 쪽도 차단하지 않은 사람 */
    fun findClose(userId: Long, otherIds: Collection<Long>): Map<Long, ClosePerson> =
        findKnown(userId, otherIds).filterValues { !it.blocksMe }

    /** [findClose] 에 [userId] 를 차단한 사람까지 더한 것. 차단당한 것이 드러나지 않게 답할 때 쓴다 */
    fun findKnown(userId: Long, otherIds: Collection<Long>): Map<Long, ClosePerson> {
        if (otherIds.isEmpty()) return emptyMap()
        val friendIds = friendshipRepository.findAllTo(userId, otherIds).associate { it.otherId to it.friendId }
        val friendNames = publicProfileService.namesOf(friendIds.keys)
        val colleagues = wardMemberRepository.findColleagues(userId, otherIds).associateBy { it.userId }
        val blocks = userBlockRepository.findAllAmong(otherIds + userId)
        val blockedByMe = blocks.filter { it.userId == userId }.mapTo(HashSet()) { it.blockedId }
        val blockingMe = blocks.filter { it.blockedId == userId }.mapTo(HashSet()) { it.userId }

        return (otherIds.toSet() - blockedByMe).mapNotNull { otherId ->
            val colleague = colleagues[otherId]
            val name = friendNames[otherId] ?: colleague?.name ?: return@mapNotNull null
            ClosePerson(otherId, name, friendIds[otherId], colleague?.memberId, blocksMe = otherId in blockingMe)
        }.associateBy { it.userId }
    }
}

data class ClosePerson(
    val userId: Long,
    /** 친구면 친구가 정한 이름, 아니면 병동에서 보이는 이름 */
    val name: String,
    val friendId: Long?,
    val wardMemberId: Long?,
    val blocksMe: Boolean,
)
