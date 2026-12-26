package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.friend.dto.PersonReference
import duit.server.domain.friend.dto.UserBlockResponse
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.profile.service.PeopleTransaction
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 차단. 상대에게 알리지 않는다 */
@Service
@Transactional(readOnly = true)
class UserBlockService(
    private val userBlockRepository: UserBlockRepository,
    private val personFinder: PersonFinder,
    private val friendConnector: FriendConnector,
    private val peopleTransaction: PeopleTransaction,
    private val securityUtil: SecurityUtil,
) {

    fun getBlocks(): List<UserBlockResponse> =
        userBlockRepository.findBlocks(securityUtil.getCurrentUserId()).map(UserBlockResponse::from)

    @Transactional(propagation = Propagation.SUPPORTS)
    fun block(person: PersonReference, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        val otherId = personFinder.find(userId, person)
        peopleTransaction.run(listOf(userId, otherId)) { friendConnector.block(userId, otherId, now) }
    }

    /** 차단만 푼다. 친구로 돌아가지는 않는다. 이미 풀었으면 그대로 끝낸다 */
    @Transactional
    fun unblock(blockId: Long) = userBlockRepository.deleteByOwner(securityUtil.getCurrentUserId(), blockId)
}
