package duit.server.domain.friend.service

import duit.server.domain.friend.entity.FriendRequest
import duit.server.domain.friend.repository.FriendLinkRepository
import duit.server.domain.friend.repository.FriendRequestRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 지나서 아무도 볼 수 없는 링크와 요청을 지운다 */
@Service
class FriendCleanupService(
    private val friendLinkRepository: FriendLinkRepository,
    private val friendRequestRepository: FriendRequestRepository,
) {

    /** @return 지운 행의 수 */
    @Transactional
    fun deleteExpired(now: LocalDateTime = LocalDateTime.now()): Int =
        friendLinkRepository.deleteExpired(before = now) + friendRequestRepository.deleteExpired(before = now - FriendRequest.OPEN_FOR)
}
