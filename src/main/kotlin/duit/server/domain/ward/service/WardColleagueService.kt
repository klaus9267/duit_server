package duit.server.domain.ward.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.friend.service.ColleagueReader
import duit.server.domain.friend.service.FriendConnector
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.ward.repository.WardMemberRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/** 같은 병동 사람과 친구가 되는 길 */
@Service
class WardColleagueService(
    private val wardMemberRepository: WardMemberRepository,
    private val friendshipRepository: FriendshipRepository,
    private val userBlockRepository: UserBlockRepository,
    private val friendConnector: FriendConnector,
    private val peopleTransaction: PeopleTransaction,
    private val securityUtil: SecurityUtil,
) : ColleagueReader {

    /** 친구가 되자고 한다. 상대가 확인하면 친구가 되고, 상대도 나에게 요청해 두었으면 바로 친구가 된다 */
    fun befriend(memberId: Long, now: LocalDateTime = LocalDateTime.now()): FriendAcceptResponse {
        val userId = securityUtil.getCurrentUserId()
        val otherId = wardMemberRepository.findColleagueId(userId, memberId) ?: throw EntityNotFoundException("이미 병동에 없는 사람입니다")
        require(otherId != userId) { "나에게는 친구 요청을 보낼 수 없습니다" }
        return peopleTransaction.run(listOf(userId, otherId)) {
            check(!userBlockRepository.hasBlocked(userId, otherId)) { "차단한 사람입니다. 먼저 차단을 풀어 주세요" }
            FriendAcceptResponse(friendshipRepository.findFriendId(userId, otherId) ?: friendConnector.request(userId, otherId, now))
        }
    }

    override fun readWardNames(userId: Long, otherIds: Collection<Long>): Map<Long, String> =
        if (otherIds.isEmpty()) emptyMap() else wardMemberRepository.findColleagues(userId, otherIds).associate { it.userId to it.wardName }
}
