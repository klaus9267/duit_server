package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.tidied
import duit.server.domain.common.limit.CodeAttemptLimiter
import duit.server.domain.common.link.RandomTokens
import duit.server.domain.common.link.WebLinks
import duit.server.domain.friend.dto.FriendRoomCodeRequest
import duit.server.domain.friend.dto.FriendRoomCompleteRequest
import duit.server.domain.friend.dto.FriendRoomMemberResponse
import duit.server.domain.friend.dto.FriendRoomPreviewResponse
import duit.server.domain.friend.dto.FriendRoomRequest
import duit.server.domain.friend.dto.FriendRoomResponse
import duit.server.domain.friend.entity.FriendRoom
import duit.server.domain.friend.entity.FriendRoomMember
import duit.server.domain.friend.entity.FriendRoomStatus
import duit.server.domain.friend.repository.FriendGroupRepository
import duit.server.domain.friend.repository.FriendRoomMemberRepository
import duit.server.domain.friend.repository.FriendRoomRepository
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.profile.service.PublicProfileService
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.domain.Limit
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 여럿이 한꺼번에 친구가 되는 방. 들어오고 나가고 끝내는 요청은 모두 방을 연 사람을 잠가 하나씩 지나간다.
 *
 * 닫힌 방, 없는 방, 연 사람이 나를 차단한 방은 모두 같은 404 로 답한다
 */
@Service
@Transactional(readOnly = true)
class FriendRoomService(
    private val friendRoomRepository: FriendRoomRepository,
    private val friendRoomMemberRepository: FriendRoomMemberRepository,
    private val friendGroupRepository: FriendGroupRepository,
    private val friendGatherer: FriendGatherer,
    private val userBlockRepository: UserBlockRepository,
    private val userRepository: UserRepository,
    private val peopleTransaction: PeopleTransaction,
    private val publicProfileService: PublicProfileService,
    private val codeAttemptLimiter: CodeAttemptLimiter,
    private val webLinks: WebLinks,
    private val securityUtil: SecurityUtil,
) {

    /** 새 방을 연다. 열어 둔 방이 있으면 닫는다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun open(request: FriendRoomRequest, now: LocalDateTime = LocalDateTime.now()): FriendRoomResponse {
        val userId = securityUtil.getCurrentUserId()
        val name = request.name.tidied().also { require(it.isNotEmpty()) { "방 이름을 적어 주세요" } }
        return peopleTransaction.run(listOf(userId)) {
            friendRoomRepository.findOpenByHosts(listOf(userId), now).forEach { it.close(now) }
            val host = userRepository.getReferenceById(userId)
            val room = friendRoomRepository.save(
                FriendRoom(
                    host = host,
                    name = name,
                    code = unusedCode(now),
                    token = RandomTokens.next(),
                    gatheringId = request.groupId?.let { gatheringOf(userId, it) },
                    createdAt = now.truncatedTo(ChronoUnit.SECONDS),
                )
            )
            friendRoomMemberRepository.save(FriendRoomMember(room = room, user = host))
            responseOf(room, userId, now)
        }
    }

    /** 방에 있는 사람이 새로 들어온 사람과 끝났는지를 확인한다 */
    fun get(roomId: Long, now: LocalDateTime = LocalDateTime.now()): FriendRoomResponse =
        responseOf(friendRoomRepository.findByIdOrNull(roomId) ?: throw closedRoom(), securityUtil.getCurrentUserId(), now)

    /** 번호로 방을 찾는다. 들어가기 전에 누가 연 어떤 방인지 보여 준다 */
    fun find(request: FriendRoomCodeRequest, clientIp: String, now: LocalDateTime = LocalDateTime.now()): FriendRoomPreviewResponse {
        val userId = securityUtil.getCurrentUserId()
        val room = codeAttemptLimiter.attempt(userId, clientIp) {
            friendRoomRepository.findOpenByCode(request.code, now, Limit.of(1)).firstOrNull()?.takeIf { isVisibleTo(userId, it) }
        } ?: throw closedRoom()
        return previewOf(room, userId)
    }

    /** QR 로 연 방. 로그인하지 않아도 된다 */
    fun preview(token: String, now: LocalDateTime = LocalDateTime.now()): FriendRoomPreviewResponse {
        val viewerId = securityUtil.getCurrentUserIdOrNull()
        val room = friendRoomRepository.findByToken(token)
            ?.takeIf { it.status(now) == FriendRoomStatus.OPEN && (viewerId == null || isVisibleTo(viewerId, it)) }
            ?: throw closedRoom()
        return previewOf(room, viewerId)
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    fun join(token: String, now: LocalDateTime = LocalDateTime.now()): FriendRoomResponse {
        val userId = securityUtil.getCurrentUserId()
        val hostId = friendRoomRepository.findHostId(token) ?: throw closedRoom()
        return peopleTransaction.run(listOf(userId, hostId)) {
            val room = friendRoomRepository.findByToken(token) ?: throw closedRoom()
            val members = friendRoomMemberRepository.findMembers(listOf(room.id!!))
            // 이미 들어와 있으면 방이 끝난 뒤여도 그대로 답한다. 응답을 받지 못해 다시 누른 것일 수 있다
            if (members.none { it.userId == userId }) enter(room, userId, members.size, now)
            responseOf(room, userId, now)
        }
    }

    /** 스스로 나가거나, 연 사람이 내보낸다. 연 사람이 나가면 방이 닫힌다. 이미 없는 사람이면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun remove(roomId: Long, memberId: Long, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        val hostId = friendRoomRepository.findHostId(roomId) ?: return
        peopleTransaction.run(listOf(hostId)) {
            val member = friendRoomMemberRepository.findMembers(listOf(roomId)).find { it.id == memberId }
            when {
                member == null || userId !in listOf(member.userId, hostId) -> Unit
                member.userId == hostId -> friendRoomRepository.findByIdOrNull(roomId)?.close(now) ?: Unit
                else -> friendRoomMemberRepository.deleteAllByIdInBatch(listOf(memberId))
            }
        }
    }

    /** 연 사람이 화면에서 본 사람들과 모두 서로 친구가 된다. 그사이 나간 사람은 빼고, 그사이 들어온 사람이 있으면 409 로 다시 보게 한다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun complete(roomId: Long, request: FriendRoomCompleteRequest, now: LocalDateTime = LocalDateTime.now()): FriendRoomResponse {
        val userId = securityUtil.getCurrentUserId()
        if (friendRoomRepository.findHostId(roomId) != userId) throw closedRoom()
        return peopleTransaction.run(friendRoomMemberRepository.findMembers(listOf(roomId)).map { it.userId }) {
            val room = friendRoomRepository.findByIdOrNull(roomId) ?: throw closedRoom()
            if (room.status(now) == FriendRoomStatus.OPEN) complete(room, request.memberIds, now)
            if (!room.completed) throw closedRoom()
            responseOf(room, userId, now)
        }
    }

    // 요청에 적힌 사람은 잠그기 전에 읽은 목록에도 있었다. 그래서 여기서 남은 사람은 모두 잠겨 있다
    private fun complete(room: FriendRoom, seenIds: Set<Long>, now: LocalDateTime) {
        val members = friendRoomMemberRepository.findMembers(listOf(room.id!!))
        check(members.all { it.id in seenIds }) { "그사이 들어온 사람이 있습니다. 다시 확인해 주세요" }
        check(members.size > 1) { "아직 들어온 사람이 없습니다" }
        friendGatherer.gather(members.map { it.userId }, room.gathering, room.name, now)
        room.complete(now)
    }

    private fun enter(room: FriendRoom, userId: Long, memberCount: Int, now: LocalDateTime) {
        val hostId = room.host.id!!
        if (room.status(now) != FriendRoomStatus.OPEN || !isVisibleTo(userId, room)) throw closedRoom()
        check(!userBlockRepository.hasBlocked(userId, hostId)) { "차단한 사람이 연 방입니다. 먼저 차단을 풀어 주세요" }
        check(memberCount < MAX_MEMBERS) { "방이 가득 찼습니다 (${MAX_MEMBERS}명)" }
        friendRoomMemberRepository.save(FriendRoomMember(room = room, user = userRepository.getReferenceById(userId)))
    }

    private fun isVisibleTo(userId: Long, room: FriendRoom): Boolean = !userBlockRepository.hasBlocked(room.host.id!!, userId)

    private fun gatheringOf(userId: Long, groupId: Long): Long? =
        (friendGroupRepository.findByOwner(userId, groupId) ?: throw EntityNotFoundException("그룹을 찾을 수 없습니다")).gatheringId

    /** 같은 순간에 연 두 방의 번호가 겹칠 수는 있다. 들어가기 전에 방 이름과 연 사람이 보이고, QR 은 겹치지 않는다 */
    private fun unusedCode(now: LocalDateTime): String {
        val used = friendRoomRepository.findOpenCodes(now)
        check(used.size < MAX_OPEN_ROOMS) { "지금 열려 있는 방이 너무 많습니다. 잠시 뒤에 다시 열어 주세요" }
        return generateSequence { RandomTokens.code(FriendRoom.CODE_LENGTH, DIGITS) }.first { it !in used }
    }

    private fun responseOf(room: FriendRoom, userId: Long, now: LocalDateTime): FriendRoomResponse {
        val members = friendRoomMemberRepository.findMembers(listOf(room.id!!))
        if (members.none { it.userId == userId }) throw closedRoom()

        val hostId = room.host.id!!
        val names = publicProfileService.namesOf(members.map { it.userId })
        return FriendRoomResponse.from(
            room = room,
            status = room.status(now),
            url = webLinks.friendRoom(room.token),
            hosting = userId == hostId,
            members = members.map { FriendRoomMemberResponse(it.id, names.getValue(it.userId), it.userId == hostId, it.userId == userId) },
            groupId = if (room.completed) friendGroupRepository.findAllByGathering(room.gathering, listOf(userId)).firstOrNull()?.id else null,
        )
    }

    private fun previewOf(room: FriendRoom, viewerId: Long?): FriendRoomPreviewResponse {
        val memberIds = friendRoomMemberRepository.findMembers(listOf(room.id!!)).map { it.userId }
        val names = publicProfileService.namesOf(memberIds.take(PREVIEW_MEMBERS))
        return FriendRoomPreviewResponse.from(
            room = room,
            hostName = publicProfileService.nameOf(room.host.id!!),
            memberNames = memberIds.mapNotNull(names::get),
            memberCount = memberIds.size,
            joined = viewerId in memberIds,
        )
    }

    private fun closedRoom() = EntityNotFoundException("닫혔거나 없는 방입니다")

    companion object {
        const val MAX_MEMBERS = 50
        const val PREVIEW_MEMBERS = 3

        /** 네 자리 번호의 5분의 1. 넘으면 아무 번호나 넣어도 방에 닿기 쉬워진다 */
        private const val MAX_OPEN_ROOMS = 2_000
        private const val DIGITS = "0123456789"
    }
}
