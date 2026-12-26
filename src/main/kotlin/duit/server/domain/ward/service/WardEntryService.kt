package duit.server.domain.ward.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.common.extensions.tidied
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.ward.dto.MyWardResponse
import duit.server.domain.ward.dto.WardApplyRequest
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
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDateTime

/** 병동을 만들거나 병동에 들어간다. 들어가는 길은 초대와, 병동 이름으로 찾아가 병동을 맡은 사람에게 확인받는 것 둘이다 */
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
    private val transactionTemplate: TransactionTemplate,
    private val securityUtil: SecurityUtil,
) {

    /** 병동을 만들고 맡는다. 이미 같은 이름의 병동에 들어가 있으면 그대로 답한다. 응답을 받지 못해 다시 누른 것일 수 있다 */
    fun create(request: WardCreateRequest, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        val userId = securityUtil.getCurrentUserId()
        val hospital = request.hospital.tidied()
        val name = request.name.tidied()
        require(hospital.isNotEmpty()) { "병원 이름을 적어 주세요" }
        require(name.count { !it.isWhitespace() } >= Ward.MIN_NAME_LENGTH) { "병동 이름은 ${Ward.MIN_NAME_LENGTH}자 이상이어야 합니다" }
        val nameKey = Ward.nameKeyOf(hospital, name)
        val myName = WardNames.tidy(request.myName)

        if (!hasJoined(userId, nameKey)) {
            val sameNameId = wardRepository.findByNameKey(nameKey)?.id
            try {
                transactionTemplate.executeRetryingDeadlock {
                    sameNameId?.let { releaseName(it, now) }
                    val rules = WardRules(request.approvalRequired, request.openUpload)
                    val ward = wardRepository.save(Ward(null, hospital, name, rules, wardRepository.newInvite(now), createdAt = now))
                    enter(ward, userId, myName, request.visibility, owner = true, now = now)
                }
            } catch (e: DataIntegrityViolationException) {
                // 같은 이름의 병동이나 내가 두 번 누른 것이 한발 먼저 저장됐다
                if (!hasJoined(userId, nameKey)) throw ApiException(ErrorCode.WARD_ALREADY_EXISTS)
            }
        }
        return myWardReader.read(userId, now)
    }

    /** 그 이름의 병동이 이미 있어 새로 만들 수 없는지 */
    fun lookUp(hospital: String, name: String, now: LocalDateTime = LocalDateTime.now()): WardLookupResponse {
        val ward = wardRepository.findByNameKey(Ward.nameKeyOf(hospital.tidied(), name.tidied()))
        val memberCount = ward?.let { wardMemberRepository.countByWard(it.id!!) } ?: 0
        if (ward == null || !holdsName(ward, memberCount, now)) return WardLookupResponse.ABSENT

        val joined = wardMemberRepository.findByUser(securityUtil.getCurrentUserId())?.ward?.id == ward.id
        return WardLookupResponse(exists = true, memberCount = memberCount.toInt(), joined = joined)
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
            requireNoWard(userId)

            val guarded = wardJoinRequestRepository.findAllByUser(userId).any { it.ward.id == wardId && it.guarded }
            if (locked.ward.rules.approvalRequired || guarded) {
                ask(locked, userId, name, request.visibility, invited = true, now = now)
                return@run false
            }
            requireRoom(locked)
            enter(locked.ward, userId, name, request.visibility, owner = false, now = now)
            true
        }
        if (entered) wardRosterFiller.fill(userId)
        return myWardReader.read(userId, now)
    }

    /** 초대 없이 병동 이름으로 찾아가 들어가고 싶다고 한다. 늘 병동을 맡은 사람이 확인한다 */
    fun apply(request: WardApplyRequest, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        val userId = securityUtil.getCurrentUserId()
        val myName = WardNames.tidy(request.myName)
        val wardId = wardRepository.findByNameKey(Ward.nameKeyOf(request.hospital.tidied(), request.name.tidied()))?.id
            ?: throw EntityNotFoundException("없는 병동입니다")
        wardTransaction.run(wardId) { locked ->
            if (locked.hasMember(userId)) return@run
            requireNoWard(userId)
            ask(locked, userId, myName, request.visibility, invited = false, now = now)
        }
        return myWardReader.read(userId, now)
    }

    /** 들어가고 싶다고 한 것을 거둔다. 이미 없으면 그대로 끝낸다 */
    fun cancelRequest() {
        val userId = securityUtil.getCurrentUserId()
        transactionTemplate.executeWithoutResult { cancelRequests(userId) }
    }

    fun accept(requestId: Long, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        wardTransaction.runMine { locked, me ->
            locked.requireOwner(me)
            val request = wardJoinRequestRepository.findByIdOrNull(requestId)
                ?.takeIf { it.ward.id == locked.ward.id && it.isWaiting(now) }
                ?: throw EntityNotFoundException("없거나 이미 끝난 요청입니다")
            val userId = request.user.id!!
            requireRoom(locked)
            check(wardMemberRepository.findByUser(userId) == null) { "그사이 다른 병동에 들어간 사람입니다" }

            wardJoinRequestRepository.deleteAllByIdInBatch(listOf(requestId))
            val dutyCount = enter(locked.ward, userId, request.name, request.visibility, owner = false, now = now)
            wardRosterFiller.startAfterCommit(listOf(userId))
            wardNotices.accepted(locked.ward, userId, dutyCount)
        }
        return myWardReader.read(securityUtil.getCurrentUserId(), now)
    }

    /** 들어오고 싶다는 요청을 받지 않는다. 이미 끝난 요청이면 그대로 끝낸다 */
    fun decline(requestId: Long, now: LocalDateTime = LocalDateTime.now()) = wardTransaction.runMine { locked, me ->
        locked.requireOwner(me)
        wardJoinRequestRepository.findByIdOrNull(requestId)?.takeIf { it.ward.id == locked.ward.id && it.isWaiting(now) }?.decline() ?: Unit
    }

    /** @return 근무표에서 찾은 자기 근무의 수. 달력에 채워진다 */
    private fun enter(ward: Ward, userId: Long, name: String, visibility: WardVisibility, owner: Boolean, now: LocalDateTime): Int {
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
        cancelRequests(userId)
        return wardPeople.find(ward.id!!, name)?.let { wardPeople.link(member, it, now) } ?: 0
    }

    private fun ask(locked: LockedWard, userId: Long, name: String, visibility: WardVisibility, invited: Boolean, now: LocalDateTime) {
        val ward = locked.ward
        val previous = wardJoinRequestRepository.findAllByUser(userId).find { it.ward.id == ward.id }
        if (previous?.isWaiting(now) != true) {
            check(wardJoinRequestRepository.countWaiting(ward.id!!, since = now - WardJoinRequest.OPEN_FOR) < MAX_WAITING) {
                "답을 기다리는 사람이 많아 지금은 요청할 수 없습니다"
            }
        }
        cancelRequests(userId, exceptWardId = ward.id)

        val request = previous?.apply { requestAgain(name, visibility, invited, now) } ?: wardJoinRequestRepository.save(
            WardJoinRequest(
                ward = ward,
                user = userRepository.getReferenceById(userId),
                name = name,
                visibility = visibility,
                invited = invited,
                requestedAt = now,
            )
        )
        if (request.takeNotice(now)) {
            wardNotices.joinRequested(ward, locked.owner.user.id!!, name, inRoster = wardPeople.find(ward.id!!, name) != null)
        }
    }

    /** 한 사람은 한 병동에만 들어가므로, 한 곳에 들어가거나 새로 요청하면 다른 곳에 해 둔 요청은 거둔다 */
    private fun cancelRequests(userId: Long, exceptWardId: Long? = null) {
        val ids = wardJoinRequestRepository.findAllByUser(userId)
            .filter { it.status != WardJoinRequestStatus.CANCELLED && it.ward.id != exceptWardId }
            .map { it.id!! }
        if (ids.isNotEmpty()) wardJoinRequestRepository.cancelAll(ids)
    }

    /** 이미 같은 이름의 병동에 들어가 있는지. 다른 병동에 들어가 있으면 409 */
    private fun hasJoined(userId: Long, nameKey: String): Boolean {
        val ward = wardMemberRepository.findByUser(userId)?.ward ?: return false
        check(Ward.nameKeyOf(ward.hospital, ward.name) == nameKey) { ALREADY_IN_OTHER_WARD }
        return true
    }

    private fun requireNoWard(userId: Long) = check(wardMemberRepository.findByUser(userId) == null) { ALREADY_IN_OTHER_WARD }

    private fun requireRoom(locked: LockedWard) = check(locked.members.size < MAX_MEMBERS) { "병동에 들어올 수 있는 사람이 가득 찼습니다 (${MAX_MEMBERS}명)" }

    /** 오래 혼자 있던 병동이면 새로 만드는 사람에게 이름을 내준다. 이름만 잡아 둔 병동 때문에 진짜 병동 사람들이 만들지 못하면 안 된다 */
    private fun releaseName(wardId: Long, now: LocalDateTime) {
        val ward = wardRepository.findForUpdate(wardId) ?: return
        if (holdsName(ward, wardMemberRepository.countByWard(wardId), now)) throw ApiException(ErrorCode.WARD_ALREADY_EXISTS)
        wardRepository.releaseName(wardId)
    }

    private fun holdsName(ward: Ward, memberCount: Long, now: LocalDateTime): Boolean =
        memberCount > 1 || memberCount == 1L && ward.createdAt > now - NAME_HELD_ALONE_FOR

    companion object {
        const val MAX_MEMBERS = 200
        const val MAX_WAITING = 100

        /** 병동을 만들고 이만큼은 혼자여도 이름을 지킨다 */
        private val NAME_HELD_ALONE_FOR: Duration = Duration.ofDays(7)
        private const val ALREADY_IN_OTHER_WARD = "이미 다른 병동에 들어가 있습니다. 먼저 그 병동에서 나와 주세요"
    }
}
