package duit.server.domain.ward.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.tidied
import duit.server.domain.common.limit.FailureLimiter
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.ward.dto.MyWardResponse
import duit.server.domain.ward.dto.WardCreateRequest
import duit.server.domain.ward.dto.WardJoinRequestBody
import duit.server.domain.ward.dto.WardLookupResponse
import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardJoinRequest
import duit.server.domain.ward.entity.WardJoinRequestStatus
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.WardRules
import duit.server.domain.ward.entity.WardVisibility
import duit.server.domain.ward.repository.WardJoinRequestRepository
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardRepository
import duit.server.domain.ward.repository.newInvite
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDateTime

/** 병동을 만들거나 초대를 받아 병동에 들어간다. 이름으로 남의 병동을 찾아가는 길은 없다 */
@Service
class WardEntryService(
    private val wardRepository: WardRepository,
    private val wardMemberRepository: WardMemberRepository,
    private val wardJoinRequestRepository: WardJoinRequestRepository,
    private val userRepository: UserRepository,
    private val wardPeople: WardPeople,
    private val wardRosterFiller: WardRosterFiller,
    private val wardNotices: WardNotices,
    private val myWardReader: MyWardReader,
    private val wardTransaction: WardTransaction,
    private val peopleTransaction: PeopleTransaction,
    private val transactionTemplate: TransactionTemplate,
    private val securityUtil: SecurityUtil,
) {
    /** 근무표에 없는 이름으로 들어간 횟수. 들어갔다 나오기를 되풀이하며 아직 들어오지 않은 사람의 이름을 알아낼 수 없게 한다 */
    private val missingNameLimiter = FailureLimiter(maxFailures = 5, window = Duration.ofMinutes(10))

    /**
     * 병동을 만들고 맡는다. 같은 이름의 병동이 있어도 알려 주지 않고 따로 만든다. 남의 병동이 듀잇에 있는지 이름으로 떠볼 수 없어야 한다.
     * 그 이름의 병동에 이미 들어가 있으면 그대로 답한다. 응답을 받지 못해 다시 누른 것일 수 있다
     */
    fun create(request: WardCreateRequest, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        val userId = securityUtil.getCurrentUserId()
        val hospital = request.hospital.tidied()
        val name = request.name.tidied()
        require(hospital.isNotEmpty()) { "병원 이름을 적어 주세요" }
        require(name.count { !it.isWhitespace() } >= Ward.MIN_NAME_LENGTH) { "병동 이름은 ${Ward.MIN_NAME_LENGTH}자 이상이어야 합니다" }
        val myName = WardNames.tidy(request.myName)

        // 두 번 눌러도 하나만 생기게 나를 잠근다
        val wardId = peopleTransaction.run(listOf(userId)) {
            findJoined(userId, hospital, name)?.id ?: run {
                requireFewWards(userId, now)
                val rules = WardRules(request.approvalRequired, request.openUpload)
                val ward = wardRepository.save(Ward(null, hospital, name, rules, wardRepository.newInvite(now), createdAt = now))
                enter(ward, userId, myName, request.visibility, owner = true, now = now)
                ward.id!!
            }
        }
        return myWardReader.readIn(userId, wardId, now)
    }

    /** 내가 들어가 있는 병동이면 그렇다고 답하고, 아니면 그 병동이 있든 없든 똑같이 없다고 답한다 */
    fun lookUp(hospital: String, name: String): WardLookupResponse {
        val ward = findJoined(securityUtil.getCurrentUserId(), hospital.tidied(), name.tidied()) ?: return WardLookupResponse.ABSENT
        return WardLookupResponse(exists = true, memberCount = wardMemberRepository.countByWard(ward.id!!).toInt(), joined = true)
    }

    /** 초대로 들어간다. 병동을 맡은 사람이 확인하기로 한 병동이면 요청만 해 둔다. 이미 들어가 있으면 그대로 답한다 */
    fun join(token: String, request: WardJoinRequestBody, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        val userId = securityUtil.getCurrentUserId()
        val name = WardNames.tidy(request.name)
        val wardId = wardRepository.findByInviteToken(token)?.id ?: throw WardInviteService.closedInvite()
        val entered = wardTransaction.run(wardId) { locked ->
            if (locked.hasMember(userId)) return@run false
            val invite = locked.ward.invite
            if (invite.token != token || !invite.isOpen(now)) throw WardInviteService.closedInvite()
            requireFewWards(userId, now, exceptWardId = wardId)

            val guarded = wardJoinRequestRepository.findAllByUser(userId).any { it.ward.id == wardId && it.guarded }
            if (locked.ward.rules.approvalRequired || guarded) {
                ask(locked, userId, name, request.visibility, now)
                return@run false
            }
            requireRoom(locked)
            missingNameLimiter.requireAllowed("$userId")
            enter(locked.ward, userId, name, request.visibility, owner = false, now = now)
            true
        }
        if (entered) wardRosterFiller.fill(userId)
        return myWardReader.readIn(userId, wardId, now).also {
            if (entered && it.ward?.run { months.isNotEmpty() && !me.inRoster } == true) missingNameLimiter.recordFailure("$userId")
        }
    }

    /** 들어가고 싶다고 한 것을 거둔다. 고르지 않으면 모두 거둔다. 이미 없으면 그대로 끝낸다 */
    fun cancelRequest(requestId: Long?) {
        val userId = securityUtil.getCurrentUserId()
        transactionTemplate.executeWithoutResult { cancelRequests(userId) { requestId == null || it.id == requestId } }
    }

    fun accept(requestId: Long, myId: Long?, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        wardTransaction.runMine(myId) { locked, me ->
            locked.requireOwner(me)
            val request = wardJoinRequestRepository.findByIdOrNull(requestId)
                ?.takeIf { it.ward.id == locked.ward.id && it.isWaiting(now) }
                ?: throw EntityNotFoundException("없거나 이미 끝난 요청입니다")
            val userId = request.user.id!!
            requireRoom(locked)
            check(wardMemberRepository.findAllByUser(userId).size < MAX_WARDS) { "그사이 다른 병동에 들어가 더 들어올 수 없는 사람입니다" }

            wardJoinRequestRepository.deleteAllByIdInBatch(listOf(requestId))
            val (member, dutyCount) = enter(locked.ward, userId, request.name, request.visibility, owner = false, now = now)
            wardRosterFiller.startAfterCommit(listOf(userId))
            wardNotices.accepted(member, dutyCount)
        }
        return myWardReader.read(securityUtil.getCurrentUserId(), myId, now)
    }

    /** 들어오고 싶다는 요청을 받지 않는다. 이미 끝난 요청이면 그대로 끝낸다 */
    fun decline(requestId: Long, myId: Long?, now: LocalDateTime = LocalDateTime.now()) = wardTransaction.runMine(myId) { locked, me ->
        locked.requireOwner(me)
        wardJoinRequestRepository.findByIdOrNull(requestId)?.takeIf { it.ward.id == locked.ward.id && it.isWaiting(now) }?.decline() ?: Unit
    }

    /** @return 들어온 사람과, 근무표에서 찾아 달력에 채워질 자기 근무의 수 */
    private fun enter(
        ward: Ward,
        userId: Long,
        name: String,
        visibility: WardVisibility,
        owner: Boolean,
        now: LocalDateTime,
    ): Pair<WardMember, Int> {
        val member = wardMemberRepository.save(
            WardMember(
                ward = ward,
                user = userRepository.getReferenceById(userId),
                name = name,
                visibility = visibility,
                owner = owner,
                joinedAt = now,
            )
        )
        cancelRequests(userId) { it.ward.id == ward.id }
        return member to (wardPeople.find(ward.id!!, name)?.let { wardPeople.link(member, it, now) } ?: 0)
    }

    private fun ask(locked: LockedWard, userId: Long, name: String, visibility: WardVisibility, now: LocalDateTime) {
        val ward = locked.ward
        val previous = wardJoinRequestRepository.findAllByUser(userId).find { it.ward.id == ward.id }
        if (previous?.isWaiting(now) != true) {
            check(wardJoinRequestRepository.countWaiting(ward.id!!, since = now - WardJoinRequest.OPEN_FOR) < MAX_WAITING) {
                "답을 기다리는 사람이 많아 지금은 요청할 수 없습니다"
            }
        }
        val request = previous?.apply { requestAgain(name, visibility, now) } ?: wardJoinRequestRepository.save(
            WardJoinRequest(
                ward = ward,
                user = userRepository.getReferenceById(userId),
                name = name,
                visibility = visibility,
                invited = true,
                requestedAt = now,
            )
        )
        if (request.takeNotice(now)) {
            wardNotices.joinRequested(locked.owner, name, inRoster = wardPeople.find(ward.id!!, name) != null)
        }
    }

    private fun cancelRequests(userId: Long, isMeant: (WardJoinRequest) -> Boolean) {
        val ids = wardJoinRequestRepository.findAllByUser(userId)
            .filter { it.status != WardJoinRequestStatus.CANCELLED && isMeant(it) }
            .map { it.id!! }
        if (ids.isNotEmpty()) wardJoinRequestRepository.cancelAll(ids)
    }

    /** 내가 들어가 있는, 그 이름의 병동 */
    private fun findJoined(userId: Long, hospital: String, name: String): Ward? =
        wardMemberRepository.findAllByUser(userId).map { it.ward }.find { it.isCalled(hospital, name) }

    /** 답을 기다리는 병동도 센다. 확인되면 들어가기 때문이다 */
    private fun requireFewWards(userId: Long, now: LocalDateTime, exceptWardId: Long? = null) {
        val waiting = wardJoinRequestRepository.findAllByUser(userId).count { it.isWaiting(now) && it.ward.id != exceptWardId }
        check(wardMemberRepository.findAllByUser(userId).size + waiting < MAX_WARDS) {
            "병동은 ${MAX_WARDS}곳까지 들어갈 수 있습니다. 먼저 다른 병동에서 나오거나 요청을 거둬 주세요"
        }
    }

    private fun requireRoom(locked: LockedWard) = check(locked.members.size < MAX_MEMBERS) { "병동에 들어올 수 있는 사람이 가득 찼습니다 (${MAX_MEMBERS}명)" }

    companion object {
        const val MAX_MEMBERS = 200
        const val MAX_WAITING = 100

        /** 한 사람이 들어가는 병동. 두세 곳의 근무표를 챙기는 사람과, 옮긴 뒤에도 전 병동에 남는 사람이 있다 */
        const val MAX_WARDS = 5
    }
}
