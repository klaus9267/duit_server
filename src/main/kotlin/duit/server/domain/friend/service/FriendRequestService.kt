package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.dto.FriendRequestResponse
import duit.server.domain.friend.dto.FriendRequestsResponse
import duit.server.domain.friend.entity.FriendRequest
import duit.server.domain.friend.repository.FriendRequestRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.profile.service.PeopleTransaction
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
@Transactional(readOnly = true)
class FriendRequestService(
    private val friendRequestRepository: FriendRequestRepository,
    private val friendshipRepository: FriendshipRepository,
    private val friendConnector: FriendConnector,
    private val friendNotices: FriendNotices,
    private val peopleTransaction: PeopleTransaction,
    private val securityUtil: SecurityUtil,
) {

    fun getRequests(now: LocalDateTime = LocalDateTime.now()): FriendRequestsResponse {
        val userId = securityUtil.getCurrentUserId()
        val since = now - FriendRequest.OPEN_FOR
        return FriendRequestsResponse(
            received = friendRequestRepository.findReceived(userId, since).map(FriendRequestResponse::from),
            sent = friendRequestRepository.findSent(userId, since).map(FriendRequestResponse::from),
        )
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    fun accept(requestId: Long, now: LocalDateTime = LocalDateTime.now()): FriendAcceptResponse {
        val userId = securityUtil.getCurrentUserId()
        val (requesterId, receiverId) = friendRequestRepository.findPair(userId, requestId) ?: throw goneRequest()
        if (receiverId != userId) throw goneRequest()
        return peopleTransaction.run(listOf(requesterId, receiverId)) {
            FriendAcceptResponse(friendshipRepository.findFriendId(userId, requesterId) ?: accept(requesterId, userId, now))
        }
    }

    /** 받은 요청이면 거절하고, 보낸 요청이면 거둔다. 상대에게 알리지 않는다. 이미 없는 요청이면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun remove(requestId: Long, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        val (requesterId, receiverId) = friendRequestRepository.findPair(userId, requestId) ?: return
        peopleTransaction.run(listOf(requesterId, receiverId)) {
            friendRequestRepository.findByPair(requesterId, receiverId)?.run { if (requesterId == userId) cancel() else decline(now) }
                ?: Unit
        }
    }

    private fun accept(requesterId: Long, userId: Long, now: LocalDateTime): Long {
        friendRequestRepository.findByPair(requesterId, userId)?.takeIf { it.isAnswerable(now) } ?: throw goneRequest()
        return friendConnector.connect(userId, requesterId, now).also { friendNotices.becameFriends(userId, requesterId) }
    }

    private fun goneRequest() = EntityNotFoundException("없거나 이미 끝난 요청입니다")
}
