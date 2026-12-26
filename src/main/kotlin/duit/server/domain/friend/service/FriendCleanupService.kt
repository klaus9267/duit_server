package duit.server.domain.friend.service

import duit.server.domain.friend.entity.FriendRequest
import duit.server.domain.friend.repository.FriendLinkRepository
import duit.server.domain.friend.repository.FriendRequestRepository
import duit.server.domain.friend.repository.FriendRoomRepository
import duit.server.domain.friend.repository.NearbyPersonRepository
import duit.server.domain.friend.repository.NearbyPressRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 지나서 아무도 볼 수 없는 링크, 요청, 방과 화면을 닫은 사람을 지운다 */
@Service
class FriendCleanupService(
    private val friendLinkRepository: FriendLinkRepository,
    private val friendRequestRepository: FriendRequestRepository,
    private val friendRoomRepository: FriendRoomRepository,
    private val nearbyPersonRepository: NearbyPersonRepository,
    private val nearbyPressRepository: NearbyPressRepository,
) {

    /** @return 지운 행의 수 */
    @Transactional
    fun deleteExpired(now: LocalDateTime = LocalDateTime.now()): Int {
        val yesterday = now.minusDays(1)
        return friendLinkRepository.deleteExpired(before = now) +
            friendRequestRepository.deleteExpired(before = now - FriendRequest.OPEN_FOR) +
            friendRoomRepository.deleteExpired(before = yesterday) +
            nearbyPersonRepository.deleteStale(before = yesterday) +
            nearbyPressRepository.deleteStale(before = yesterday)
    }
}
