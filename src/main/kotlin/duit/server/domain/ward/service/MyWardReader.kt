package duit.server.domain.ward.service

import duit.server.domain.friend.entity.FriendRequest
import duit.server.domain.friend.repository.FriendRequestRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.ward.dto.MyWardRequestResponse
import duit.server.domain.ward.dto.MyWardResponse
import duit.server.domain.ward.dto.MyWardsResponse
import duit.server.domain.ward.dto.WardJoinRequestResponse
import duit.server.domain.ward.dto.WardMemberResponse
import duit.server.domain.ward.dto.WardMembershipResponse
import duit.server.domain.ward.dto.WardResponse
import duit.server.domain.ward.entity.WardJoinRequest
import duit.server.domain.ward.entity.WardJoinRequestStatus
import duit.server.domain.ward.entity.WardMember
import duit.server.domain.ward.entity.owner
import duit.server.domain.ward.repository.WardJoinRequestRepository
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardPersonRepository
import duit.server.domain.ward.repository.WardRosterRepository
import duit.server.domain.ward.repository.findMine
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.YearMonth

/** 내 병동 화면에 보이는 것을 모은다 */
@Component
@Transactional(readOnly = true)
class MyWardReader(
    private val wardMemberRepository: WardMemberRepository,
    private val wardPersonRepository: WardPersonRepository,
    private val wardJoinRequestRepository: WardJoinRequestRepository,
    private val wardRosterRepository: WardRosterRepository,
    private val friendshipRepository: FriendshipRepository,
    private val friendRequestRepository: FriendRequestRepository,
    private val wardPeople: WardPeople,
) {

    /** 내가 [myId] 인 병동. 고르지 않았는데 들어가 있는 곳이 없으면 마지막에 한 요청을 준다 */
    fun read(userId: Long, myId: Long?, now: LocalDateTime): MyWardResponse {
        val me = wardMemberRepository.findMine(userId, myId)
        return MyWardResponse(
            ward = me?.let { describe(it, now) },
            request = if (me == null && myId == null) findRequests(userId, now).firstNotNullOfOrNull(::describeRequest) else null,
        )
    }

    /** 방금 만들었거나 들어가려 한 병동 */
    fun readIn(userId: Long, wardId: Long, now: LocalDateTime): MyWardResponse {
        val me = wardMemberRepository.findAllByUser(userId).find { it.ward.id == wardId }
        return MyWardResponse(
            ward = me?.let { describe(it, now) },
            request = if (me == null) findRequests(userId, now).find { it.ward.id == wardId }?.let(::describeRequest) else null,
        )
    }

    fun readAll(userId: Long, now: LocalDateTime) = MyWardsResponse(
        wards = wardMemberRepository.findAllByUser(userId).map { describe(it, now) },
        requests = findRequests(userId, now).mapNotNull(::describeRequest),
    )

    private fun describe(me: WardMember, now: LocalDateTime): WardResponse {
        val ward = me.ward
        val wardId = ward.id!!
        val members = wardMemberRepository.findAllByWard(wardId)
        val isOwner = members.owner().id == me.id
        val months = wardRosterRepository.findMonths(wardId)
        return WardResponse(
            hospital = ward.hospital,
            name = ward.name,
            approvalRequired = ward.rules.approvalRequired,
            openUpload = ward.rules.openUpload,
            me = WardMembershipResponse(
                memberId = me.id!!,
                name = me.name,
                owner = isOwner,
                canUpload = me.canUpload(ward.rules, isOwner),
                inRoster = wardPersonRepository.findByMember(me.id!!) != null,
                visibility = me.visibility,
                rosterAlarm = me.rosterAlarm,
            ),
            members = describeMembers(me.user.id!!, members, now),
            waitingNames = months.lastOrNull()?.let { wardPersonRepository.findWaitingNames(wardId, it) }.orEmpty(),
            requests = if (isOwner) describeWaiting(wardId, now) else emptyList(),
            months = months.map(YearMonth::from),
        )
    }

    private fun describeMembers(userId: Long, members: List<WardMember>, now: LocalDateTime): List<WardMemberResponse> {
        val owner = members.owner()
        val otherIds = members.map { it.user.id!! } - userId
        val friendIds = if (otherIds.isEmpty()) emptyMap() else
            friendshipRepository.findAllTo(userId, otherIds).associate { it.otherId to it.friendId }
        val requestIds = if (otherIds.isEmpty()) emptyMap() else
            friendRequestRepository.findSentTo(userId, otherIds, since = now - FriendRequest.OPEN_FOR).associate { it.receiverId to it.id }
        return members.map {
            WardMemberResponse(
                memberId = it.id!!,
                name = it.name,
                owner = it === owner,
                uploader = it.uploader,
                friendId = friendIds[it.user.id],
                friendRequestId = requestIds[it.user.id],
            )
        }
    }

    private fun describeWaiting(wardId: Long, now: LocalDateTime): List<WardJoinRequestResponse> {
        val waiting = wardJoinRequestRepository.findWaiting(wardId, since = now - WardJoinRequest.OPEN_FOR)
        val names = wardPeople.namesInRosters(wardId, waiting.map { it.name })
        return waiting.map { WardJoinRequestResponse.from(it, inRoster = it.name in names) }
    }

    /** 답을 기다리거나 거절된 요청 (최근 것부터) */
    private fun findRequests(userId: Long, now: LocalDateTime): List<WardJoinRequest> = wardJoinRequestRepository.findAllByUser(userId)
        .filter { it.status != WardJoinRequestStatus.CANCELLED && it.requestedAt > now - WardJoinRequest.OPEN_FOR }

    private fun describeRequest(request: WardJoinRequest): MyWardRequestResponse? {
        // 모두 탈퇴해 확인해 줄 사람이 없는 병동이면 요청도 없던 일이 된다
        val members = wardMemberRepository.findAllByWard(request.ward.id!!)
        return if (members.isEmpty()) null else MyWardRequestResponse.from(request, members.owner())
    }
}
