package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.duty.service.DutyAccess
import duit.server.domain.duty.service.DutySpaceRoleReader
import duit.server.domain.duty.service.SharedDutyReader
import duit.server.domain.friend.dto.FriendDutiesResponse
import duit.server.domain.friend.dto.FriendResponse
import duit.server.domain.friend.dto.FriendUpdateRequest
import duit.server.domain.friend.repository.FriendRow
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.profile.service.PeopleTransaction
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Service
@Transactional(readOnly = true)
class FriendService(
    private val friendshipRepository: FriendshipRepository,
    private val friendConnector: FriendConnector,
    private val peopleTransaction: PeopleTransaction,
    private val sharedDutyReader: SharedDutyReader,
    private val dutySpaceRoleReader: DutySpaceRoleReader,
    private val securityUtil: SecurityUtil,
) {

    fun getFriends(now: LocalDateTime = LocalDateTime.now()): List<FriendResponse> {
        val friends = friendshipRepository.findFriends(securityUtil.getCurrentUserId())
        val roles = dutySpaceRoleReader.read(friends.map(FriendRow::userId))
        val statuses = sharedDutyReader.readStatuses(friends.filter { it.sharesWithMe.status }.map(FriendRow::userId), now)
        return friends.map { FriendResponse.from(it, roles[it.userId], statuses[it.userId]) }
    }

    /**
     * 친구들이 나에게 보여 주는 근무.
     *
     * @param friendIds null 이면 모든 친구
     */
    fun getDuties(from: LocalDate, to: LocalDate, friendIds: Set<Long>?): List<FriendDutiesResponse> {
        require(from <= to) { "from 이 to 보다 늦을 수 없습니다" }
        val days = ChronoUnit.DAYS.between(from, to) + 1
        require(days <= MAX_DAYS) { "한 번에 ${MAX_DAYS}일까지 볼 수 있습니다" }

        val friends = friendshipRepository.findFriends(securityUtil.getCurrentUserId())
            .filter { friendIds == null || it.friendId in friendIds }
        require(friends.size * days <= MAX_FRIEND_DAYS) { "한 번에 볼 수 있는 양을 넘었습니다. 친구를 나누어 요청해 주세요" }

        val duties = sharedDutyReader.read(friends.map { DutyAccess(it.userId, it.sharesWithMe, it.visibleFrom) }, from, to)
        return friends.map { FriendDutiesResponse.from(it.friendId, duties.getValue(it.userId)) }
    }

    @Transactional
    fun update(request: FriendUpdateRequest) = friendshipRepository.update(
        userId = securityUtil.getCurrentUserId(),
        friendIds = request.friendIds,
        favorite = request.favorite,
        duty = request.shares?.duty,
        daysOff = request.shares?.daysOff,
        sleep = request.shares?.sleep,
        status = request.shares?.status,
    )

    /** 친구를 끊는다. 상대에게 알리지 않는다. 이미 끊은 친구면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun disconnect(friendId: Long) {
        val userId = securityUtil.getCurrentUserId()
        val otherId = friendshipRepository.findFriendUserId(userId, friendId) ?: return
        peopleTransaction.run(listOf(userId, otherId)) { friendConnector.disconnect(userId, otherId) }
    }

    companion object {
        /** 한 해를 통째로 볼 수 있다 */
        const val MAX_DAYS = 366

        /** 친구 100명의 한 해 */
        const val MAX_FRIEND_DAYS = 36_600
    }
}
