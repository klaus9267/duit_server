package duit.server.domain.friend.service

import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.friend.entity.FriendRequest
import duit.server.domain.friend.entity.Friendship
import duit.server.domain.friend.entity.UserBlock
import duit.server.domain.friend.repository.FriendBatchRepository
import duit.server.domain.friend.repository.FriendRequestRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.friend.repository.FriendshipRow
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.user.repository.UserRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 사람들을 친구로 잇고 끊는다. [duit.server.domain.profile.service.PeopleTransaction] 으로 그 사람들을 잠근 안에서만 부른다 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class FriendConnector(
    private val friendshipRepository: FriendshipRepository,
    private val friendBatchRepository: FriendBatchRepository,
    private val friendRequestRepository: FriendRequestRepository,
    private val userBlockRepository: UserBlockRepository,
    private val userRepository: UserRepository,
    private val friendNotices: FriendNotices,
) {

    /** 이미 친구면 그대로 둔다. @return [userId] 의 친구 목록에서 [otherId] 를 가리키는 번호 */
    fun connect(userId: Long, otherId: Long, now: LocalDateTime): Long {
        friendshipRepository.findFriendId(userId, otherId)?.let { return it }
        listOf(userId, otherId).forEach {
            check(friendshipRepository.countFriends(it) < MAX_FRIENDS) { "친구가 너무 많아 더 추가할 수 없습니다" }
        }

        deleteRequests(userId, otherId)
        val user = userRepository.getReferenceById(userId)
        val other = userRepository.getReferenceById(otherId)
        friendshipRepository.save(Friendship(user = other, friend = user, createdAt = now))
        return friendshipRepository.save(Friendship(user = user, friend = other, createdAt = now)).id!!
    }

    /** 모두 서로 친구로 잇는다. 이미 친구인 짝은 그대로 두고, 한쪽이 차단한 짝은 건너뛴다. @return 이제 [userIds] 끼리 친구인 것 모두 */
    fun connectAll(userIds: Collection<Long>, now: LocalDateTime): List<FriendshipRow> {
        val connected = friendshipRepository.findAllAmong(userIds).map { it.userId to it.otherId }
        val blocked = userBlockRepository.findAllAmong(userIds).flatMap { listOf(it.userId to it.blockedId, it.blockedId to it.userId) }
        val everyPair = userIds.flatMap { userId -> (userIds - userId).map { userId to it } }
        friendBatchRepository.insertFriendships(everyPair - (connected + blocked).toSet(), DutySharing(), now)
        check(friendshipRepository.findCountsOver(userIds, MAX_FRIENDS).isEmpty()) { "친구가 너무 많아 더 추가할 수 없는 사람이 있습니다" }

        val friendships = friendshipRepository.findAllAmong(userIds)
        val pairs = friendships.mapTo(HashSet()) { it.userId to it.otherId }
        val answered = friendRequestRepository.findAllAmong(userIds).filter { (it.requesterId to it.receiverId) in pairs }
        friendRequestRepository.deleteAllByIdInBatch(answered.map { it.id })
        return friendships
    }

    /**
     * 친구가 되자고 한다. 상대도 나에게 요청해 두었으면 바로 친구가 된다.
     * 차단됐거나 거절당한 사람이 보내면 보낸 사람에게는 기다리는 중으로 보이고, 받는 사람에게는 보이지 않는다
     *
     * @return 바로 친구가 됐으면 친구 번호, 답을 기다리면 null
     */
    fun request(requesterId: Long, receiverId: Long, now: LocalDateTime): Long? {
        if (friendRequestRepository.findByPair(receiverId, requesterId)?.isAnswerable(now) == true) {
            return connect(requesterId, receiverId, now).also { friendNotices.becameFriends(requesterId, receiverId) }
        }

        val previous = friendRequestRepository.findByPair(requesterId, receiverId)
        if (previous?.isWaiting(now) == true) return null

        val since = now - FriendRequest.OPEN_FOR
        check(friendRequestRepository.countSent(requesterId, since) < MAX_SENT_REQUESTS) {
            "답을 기다리는 친구 요청이 너무 많습니다"
        }
        check(friendRequestRepository.countReceived(receiverId, since) < MAX_RECEIVED_REQUESTS) {
            "지금은 이 사람에게 친구 요청을 보낼 수 없습니다"
        }
        val request = previous?.apply { requestAgain(now) } ?: friendRequestRepository.save(
            FriendRequest(
                requester = userRepository.getReferenceById(requesterId),
                receiver = userRepository.getReferenceById(receiverId),
                requestedAt = now,
            )
        )
        if (userBlockRepository.hasBlocked(receiverId, requesterId)) request.decline(now)
        if (request.takeNotice(now)) friendNotices.requested(requesterId, receiverId)
        return null
    }

    /** 두 사람의 행을 함께 지운다. 그룹에 넣어 둔 것은 외래키로 함께 지워진다 */
    fun disconnect(userId: Long, otherId: Long) =
        friendshipRepository.deleteAllByIdInBatch(friendshipRepository.findPairIds(userId, otherId))

    /** 친구를 끊고, 주고받은 요청을 지우고, 다시 보내지 못하게 한다 */
    fun block(userId: Long, otherId: Long, now: LocalDateTime) {
        disconnect(userId, otherId)
        deleteRequests(userId, otherId)
        if (userBlockRepository.hasBlocked(userId, otherId)) return
        userBlockRepository.save(
            UserBlock(
                user = userRepository.getReferenceById(userId),
                blocked = userRepository.getReferenceById(otherId),
                createdAt = now,
            )
        )
    }

    /** 찾은 행만 지운다. 없는 짝을 조건으로 지우면 그 빈자리가 잠겨 남의 요청을 세운다 */
    private fun deleteRequests(userId: Long, otherId: Long) =
        friendRequestRepository.deleteAllByIdInBatch(friendRequestRepository.findPairIds(userId, otherId))

    companion object {
        /** 앱에서는 한도가 없다고 느낄 만큼 크고, 한 번에 읽어도 되는 만큼 작다 */
        const val MAX_FRIENDS = 1_000
        const val MAX_SENT_REQUESTS = 100

        /** 여러 명에게 보내는 링크가 널리 퍼져도 요청이 끝없이 쌓이지 않게 한다 */
        const val MAX_RECEIVED_REQUESTS = 300
    }
}
