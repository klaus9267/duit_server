package duit.server.domain.ward.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.limit.CodeAttemptLimiter
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.ward.dto.MyWardResponse
import duit.server.domain.ward.dto.MyWardsResponse
import duit.server.domain.ward.dto.WardLeaveRequest
import duit.server.domain.ward.dto.WardMembershipRequest
import duit.server.domain.ward.dto.WardNameRequest
import duit.server.domain.ward.dto.WardOwnerRequest
import duit.server.domain.ward.dto.WardRulesRequest
import duit.server.domain.ward.dto.WardUploaderRequest
import duit.server.domain.ward.entity.WardJoinRequest
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.WardRules
import duit.server.domain.ward.repository.WardJoinRequestRepository
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardPersonRepository
import duit.server.domain.ward.repository.WardRepository
import duit.server.domain.ward.repository.findMine
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/** 내가 들어가 있는 병동. 바꾸는 요청은 모두 [WardTransaction] 으로 병동을 잠그고 한다. `myId` 는 그 병동에서의 내 번호다 ([findMine]) */
@Service
class WardService(
    private val wardRepository: WardRepository,
    private val wardMemberRepository: WardMemberRepository,
    private val wardPersonRepository: WardPersonRepository,
    private val wardJoinRequestRepository: WardJoinRequestRepository,
    private val userRepository: UserRepository,
    private val wardPeople: WardPeople,
    private val wardRosterFiller: WardRosterFiller,
    private val wardNotices: WardNotices,
    private val myWardReader: MyWardReader,
    private val wardTransaction: WardTransaction,
    private val codeAttemptLimiter: CodeAttemptLimiter,
    private val securityUtil: SecurityUtil,
) {

    fun get(myId: Long?, now: LocalDateTime = LocalDateTime.now()): MyWardResponse =
        myWardReader.read(securityUtil.getCurrentUserId(), myId, now)

    fun getAll(now: LocalDateTime = LocalDateTime.now()): MyWardsResponse = myWardReader.readAll(securityUtil.getCurrentUserId(), now)

    fun updateRules(request: WardRulesRequest, myId: Long?): MyWardResponse = change(myId) { locked, me ->
        locked.requireOwner(me)
        locked.ward.rules = WardRules(request.approvalRequired, request.openUpload)
    }

    /** 내 근무를 언제부터 보여 줄지와 새 근무표 알림을 바꾼다 */
    fun updateMembership(request: WardMembershipRequest, myId: Long?): MyWardResponse = change(myId) { _, me ->
        me.visibility = request.visibility
        me.rosterAlarm = request.rosterAlarm
    }

    /**
     * 근무표에서 나를 다시 찾는다. 이름을 잘못 골랐거나, 근무표보다 먼저 들어와 이름이 달랐을 때 쓴다.
     * 앞서 잘못 고른 이름으로 채운 근무는 달력에서 빠진다.
     * [WardNameRequest.evenIfMissing] 이면 근무표에 없는 이름으로도 바꾸고, 다음에 올라온 근무표에 그 이름이 있으면 이어진다
     */
    fun updateName(request: WardNameRequest, clientIp: String, myId: Long?, now: LocalDateTime = LocalDateTime.now()): MyWardResponse {
        val userId = securityUtil.getCurrentUserId()
        val wardId = wardMemberRepository.findMine(userId, myId)?.ward?.id ?: throw WardTransaction.noWard()
        val name = WardNames.tidy(request.name)
        val found = codeAttemptLimiter.attempt(userId, clientIp) { wardPeople.find(wardId, name) }
        if (found == null && !request.evenIfMissing) throw noSuchName()

        wardTransaction.runMine(myId) { locked, me ->
            val person = wardPeople.find(locked.ward.id!!, name)
            me.name = name
            when {
                person != null -> wardPeople.link(me, person, now)
                request.evenIfMissing -> wardPeople.unlink(me, now)
                else -> throw noSuchName()
            }
        }
        wardRosterFiller.fill(userId)
        return myWardReader.read(userId, myId, now)
    }

    /** 근무표를 올리는 일을 맡기거나 거둔다 */
    fun updateUploader(memberId: Long, request: WardUploaderRequest, myId: Long?): MyWardResponse = change(myId) { locked, me ->
        locked.requireOwner(me)
        locked.member(memberId).uploader = request.uploader
    }

    /** 나가지 않고 병동을 맡긴다. 나는 병동에 남고, 되찾으려면 새로 맡은 사람이 다시 맡겨야 한다. 이미 그 사람이 맡고 있으면 그대로 끝낸다 */
    fun updateOwner(request: WardOwnerRequest, myId: Long?): MyWardResponse = change(myId) { locked, me ->
        if (locked.owner.id == request.memberId && me !== locked.owner) return@change
        locked.requireOwner(me)
        handOver(locked, me, request.memberId)
        me.owner = false
    }

    /**
     * 병동에서 나간다. 병동에서는 내 근무가 바로 사라지고, 내 달력은 그대로다.
     * 병동을 맡고 있으면 이어서 맡을 사람을 고르고, 마지막 사람이 나가면 병동이 없어진다. 이미 나갔으면 그대로 끝낸다
     */
    fun leave(request: WardLeaveRequest, myId: Long?) {
        if (wardMemberRepository.findMine(securityUtil.getCurrentUserId(), myId) == null) return
        wardTransaction.runMine(myId) { locked, me ->
            if (locked.members.size == 1) {
                wardRepository.deleteAllByIdInBatch(listOf(locked.ward.id!!))
            } else {
                if (me === locked.owner) handOver(locked, me, request.successorId)
                wardMemberRepository.deleteAllByIdInBatch(listOf(me.id!!))
            }
        }
    }

    /** 병동에서 내보낸다. 근무표에는 다시 가린 이름으로 남고, 초대가 열려 있어도 확인을 받아야 다시 들어온다. 이미 없는 사람이면 그대로 끝낸다 */
    fun expel(memberId: Long, myId: Long?, now: LocalDateTime = LocalDateTime.now()) = wardTransaction.runMine(myId) { locked, me ->
        locked.requireOwner(me)
        require(memberId != me.id) { "나를 내보낼 수는 없습니다. 병동에서 나가 주세요" }
        val member = locked.members.find { it.id == memberId } ?: return@runMine

        // 이 사람의 줄을 남기려면 회원을 지우기 전에 먼저 푼다
        wardPersonRepository.findByMember(memberId)?.member = null
        val userId = member.user.id!!
        val request = wardJoinRequestRepository.findAllByUser(userId).find { it.ward.id == locked.ward.id }
            ?: wardJoinRequestRepository.save(
                WardJoinRequest(
                    ward = locked.ward,
                    user = userRepository.getReferenceById(userId),
                    name = member.name,
                    visibility = member.visibility,
                    invited = false,
                    requestedAt = now,
                )
            )
        request.expel(now)
        wardMemberRepository.flush()
        wardMemberRepository.deleteAllByIdInBatch(listOf(memberId))
    }

    private fun handOver(locked: LockedWard, me: WardMember, successorId: Long?) {
        val successor = locked.member(requireNotNull(successorId) { "이어서 병동을 맡을 사람을 골라 주세요" })
        require(successor !== me) { "나 말고 다른 사람을 골라 주세요" }
        successor.owner = true
        wardMemberRepository.flush()
        wardNotices.becameOwner(successor)
    }

    private fun change(myId: Long?, action: (LockedWard, WardMember) -> Unit): MyWardResponse {
        wardTransaction.runMine(myId, action)
        return get(myId)
    }

    private fun noSuchName() = EntityNotFoundException("근무표에 없는 이름입니다")
}
