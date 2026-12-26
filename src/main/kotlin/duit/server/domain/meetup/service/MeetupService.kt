package duit.server.domain.meetup.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.meetup.dto.MeetupAnswerRequest
import duit.server.domain.meetup.dto.MeetupInvitationResponse
import duit.server.domain.meetup.dto.MeetupRequest
import duit.server.domain.meetup.dto.MeetupResponse
import duit.server.domain.meetup.dto.MeetupsResponse
import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupAnswer
import duit.server.domain.meetup.entity.MeetupGuest
import duit.server.domain.meetup.entity.MeetupPlan
import duit.server.domain.meetup.repository.MeetupGuestRepository
import duit.server.domain.meetup.repository.MeetupGuestRow
import duit.server.domain.meetup.repository.MeetupRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

/** 친구에게 그날 볼지 물어보고 답을 주고받는다. 부른 사람만 누구를 불렀는지 안다 */
@Service
@Transactional(readOnly = true)
class MeetupService(
    private val meetupRepository: MeetupRepository,
    private val meetupGuestRepository: MeetupGuestRepository,
    private val friendshipRepository: FriendshipRepository,
    private val userRepository: UserRepository,
    private val meetupNotices: MeetupNotices,
    private val peopleTransaction: PeopleTransaction,
    private val securityUtil: SecurityUtil,
) {

    fun getMeetups(today: LocalDate = LocalDate.now()): MeetupsResponse {
        val userId = securityUtil.getCurrentUserId()
        val guests = meetupGuestRepository.findGuests(userId, today, lastDay(today)).groupBy { it.meetupId }
        return MeetupsResponse(
            hosting = meetupRepository.findAllByHost(userId, today).map { MeetupResponse.from(it, guests[it.id].orEmpty()) },
            invited = meetupGuestRepository.findInvitations(userId, today).map(MeetupInvitationResponse::from),
        )
    }

    /** 그날의 약속을 [request] 대로 맞춘다. 이미 부른 친구의 답은 그대로 두고, 새로 부르거나 뺀 친구에게만 알린다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun update(date: LocalDate, request: MeetupRequest, today: LocalDate = LocalDate.now()): MeetupResponse {
        require(date in today..lastDay(today)) { "오늘부터 1년 안의 날짜여야 합니다" }
        val plan = request.toPlan()
        val userId = securityUtil.getCurrentUserId()
        return locked(userId, date, friendshipRepository.findFriendUserIds(userId, request.friendIds)) {
            val friendIds = friendshipRepository.findExistingIds(userId, request.friendIds)
            check(friendIds.isNotEmpty()) { "지금은 친구가 아닌 사람입니다" }

            val previous = meetupRepository.findByHost(userId, date)
            val wasSettled = previous?.plan?.settled == true
            val meetup = previous?.apply { this.plan = plan } ?: create(userId, date, plan, today)
            val before = findGuests(userId, date)
            replaceGuests(meetup, before, friendIds)
            val after = findGuests(userId, date)

            val justSettled = plan.settled && !wasSettled
            val known = before.filter { it.answer == MeetupAnswer.NO || !justSettled }.map { it.friendId }
            meetupNotices.invited(meetup, after.filter { it.friendId !in known }.map { it.userId })
            meetupNotices.cancelled(meetup, before.filter { it.friendId !in friendIds && it.expects(wasSettled) }.map { it.userId })
            MeetupResponse.from(meetup, after)
        }
    }

    /** 물어본 것을 거두거나 약속을 취소한다. 이미 취소했으면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun cancel(date: LocalDate) {
        val userId = securityUtil.getCurrentUserId()
        locked(userId, date) {
            val meetup = meetupRepository.findByHost(userId, date) ?: return@locked
            meetupNotices.cancelled(meetup, findGuests(userId, date).filter { it.expects(meetup.plan.settled) }.map { it.userId })
            meetupRepository.delete(meetup)
        }
    }

    /** 그날이 지날 때까지 답을 바꿀 수 있다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun answer(invitationId: Long, request: MeetupAnswerRequest, today: LocalDate = LocalDate.now()) {
        val userId = securityUtil.getCurrentUserId()
        val hostId = meetupGuestRepository.findHostId(userId, invitationId) ?: throw goneMeetup()
        peopleTransaction.run(listOf(userId, hostId)) {
            val guest = meetupGuestRepository.findByGuest(userId, invitationId)?.takeIf { it.meetup.meetOn >= today } ?: throw goneMeetup()
            if (guest.answer != request.answer) {
                guest.answer = request.answer
                meetupNotices.answered(guest.meetup, userId, request.answer)
            }
        }
    }

    /** 날짜가 지난 것을 지운다. @return 지운 수 */
    @Transactional
    fun deletePast(today: LocalDate = LocalDate.now()): Int = meetupRepository.deletePast(before = today)

    private fun create(userId: Long, date: LocalDate, plan: MeetupPlan, today: LocalDate): Meetup {
        check(meetupRepository.countByHost(userId, today) < MAX_MEETUPS) { "약속은 ${MAX_MEETUPS}개까지 잡을 수 있습니다" }
        return meetupRepository.save(Meetup(user = userRepository.getReferenceById(userId), meetOn = date, plan = plan))
    }

    private fun replaceGuests(meetup: Meetup, before: List<MeetupGuestRow>, friendIds: Collection<Long>) {
        meetupGuestRepository.deleteAllByIdInBatch(before.filter { it.friendId !in friendIds }.map { it.id })
        val added = friendIds - before.mapTo(HashSet()) { it.friendId }
        meetupGuestRepository.saveAll(added.map { MeetupGuest(meetup = meetup, friendship = friendshipRepository.getReferenceById(it)) })
    }

    private fun findGuests(userId: Long, date: LocalDate) = meetupGuestRepository.findGuests(userId, date, date)

    /** 그날 만나는 줄 알고 있어서, 취소되면 알려야 하는 사람 */
    private fun MeetupGuestRow.expects(settled: Boolean): Boolean =
        if (settled) answer != MeetupAnswer.NO else answer == MeetupAnswer.YES

    /** 고치는 사이에 친구가 끊기거나, 답이 바뀌거나, 알림을 받을 사람이 탈퇴하지 않게 나와 그날 부른 사람을 모두 잠근다 */
    private fun <T> locked(userId: Long, date: LocalDate, newGuestUserIds: Collection<Long> = emptyList(), action: () -> T): T =
        peopleTransaction.run(findGuests(userId, date).map { it.userId } + newGuestUserIds + userId, action)

    private fun lastDay(today: LocalDate): LocalDate = today.plusYears(1)

    private fun goneMeetup() = EntityNotFoundException("이미 끝났거나 취소된 약속입니다")

    companion object {
        const val MAX_MEETUPS = 100
    }
}
