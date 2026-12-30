package duit.server.domain.friend.service

import duit.server.domain.friend.dto.PersonReference
import duit.server.domain.friend.repository.FriendRequestRepository
import duit.server.domain.friend.repository.FriendshipRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** 앱이 가리킨 사람을 찾는다. 앱은 회원 번호를 모르므로 친구나 요청의 번호로 가리킨다 */
@Component
@Transactional(readOnly = true)
class PersonFinder(
    private val friendshipRepository: FriendshipRepository,
    private val friendRequestRepository: FriendRequestRepository,
) {

    /** @return [userId] 가 가리킨 사람의 회원 번호 */
    fun find(userId: Long, person: PersonReference): Long {
        require(listOfNotNull(person.friendId, person.friendRequestId).size == 1) { "사람을 가리키는 번호를 하나만 보내 주세요" }
        return person.friendId?.let { friendshipRepository.findFriendUserId(userId, it) }
            ?: person.friendRequestId?.let { findRequester(userId, it) }
            ?: throw EntityNotFoundException("이미 친구가 아니거나 없는 사람입니다")
    }

    private fun findRequester(userId: Long, requestId: Long): Long? =
        friendRequestRepository.findPair(userId, requestId)?.requesterId?.takeIf { it != userId }
}
