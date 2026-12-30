package duit.server.domain.friend.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.link.RandomTokens
import duit.server.domain.duty.service.DutySpaceRoleReader
import duit.server.domain.friend.dto.FriendAcceptResponse
import duit.server.domain.friend.dto.NearbyPersonResponse
import duit.server.domain.friend.dto.NearbyRequest
import duit.server.domain.friend.dto.NearbyResponse
import duit.server.domain.friend.dto.NearbyRoomResponse
import duit.server.domain.friend.entity.NearbyPerson
import duit.server.domain.friend.entity.NearbyPress
import duit.server.domain.friend.repository.FriendRoomMemberRepository
import duit.server.domain.friend.repository.FriendRoomRepository
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.friend.repository.NearbyPersonRepository
import duit.server.domain.friend.repository.NearbyPersonRow
import duit.server.domain.friend.repository.NearbyPressRepository
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.profile.service.PublicProfileService
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/**
 * 가까이 있는 두 사람이 친구 추가 화면을 함께 켜면 서로 떠오른다.
 *
 * 폰이 받은 번호를 보낸 사람에게만, 지금 화면을 켜 둔 사람만 알려 준다. 둘 다 눌러야 친구가 된다
 */
@Service
class NearbyService(
    private val nearbyPersonRepository: NearbyPersonRepository,
    private val nearbyPressRepository: NearbyPressRepository,
    private val friendshipRepository: FriendshipRepository,
    private val friendRoomRepository: FriendRoomRepository,
    private val friendRoomMemberRepository: FriendRoomMemberRepository,
    private val userBlockRepository: UserBlockRepository,
    private val userRepository: UserRepository,
    private val friendConnector: FriendConnector,
    private val peopleTransaction: PeopleTransaction,
    private val publicProfileService: PublicProfileService,
    private val dutySpaceRoleReader: DutySpaceRoleReader,
    private val colleagueReader: ColleagueReader,
    private val securityUtil: SecurityUtil,
) {

    /** 내가 화면을 켜 두었다고 알리고, 폰이 받은 번호의 사람과 그 사람이 연 방을 받는다 */
    @Transactional
    fun look(request: NearbyRequest, now: LocalDateTime = LocalDateTime.now()): NearbyResponse {
        val userId = securityUtil.getCurrentUserId()
        val newCode = RandomTokens.code(NearbyPerson.CODE_LENGTH, NearbyPerson.CODE_ALPHABET)
        nearbyPersonRepository.appear(userId, newCode, codeOlderThan = now - CODE_LIFETIME, now = now)

        val people = findPeople(userId, request.codes, now)
        return NearbyResponse(
            code = nearbyPersonRepository.findCode(userId) ?: newCode,
            people = describe(userId, people, request.codes, now),
            rooms = findRooms(people.map { it.userId }, now),
        )
    }

    /** 화면을 닫거나 숨기면 곧바로 사라지고, 눌러 둔 것도 없던 일이 된다 */
    @Transactional
    fun leave() {
        val userId = securityUtil.getCurrentUserId()
        nearbyPersonRepository.deleteByUser(userId)
        nearbyPressRepository.deleteAllByIdInBatch(nearbyPressRepository.findIdsByUser(userId))
    }

    /** 근처 사람을 누른다. 상대가 먼저 눌러 두었으면 바로 친구가 된다 */
    fun press(code: String, now: LocalDateTime = LocalDateTime.now()): FriendAcceptResponse {
        val userId = securityUtil.getCurrentUserId()
        val targetId = findPeople(userId, setOf(code), now).firstOrNull()?.userId
            ?: throw EntityNotFoundException("지금은 가까이에 없는 사람입니다")
        return peopleTransaction.run(listOf(userId, targetId)) { FriendAcceptResponse(press(userId, targetId, now)) }
    }

    private fun press(userId: Long, targetId: Long, now: LocalDateTime): Long? {
        friendshipRepository.findFriendId(userId, targetId)?.let { return it }
        val mine = nearbyPressRepository.findByPair(userId, targetId)
        val theirs = nearbyPressRepository.findByPair(targetId, userId)
        if (theirs != null && theirs.pressedAt > now - PRESS_LIFETIME) {
            nearbyPressRepository.deleteAllByIdInBatch(listOfNotNull(mine, theirs).map { it.id!! })
            return friendConnector.connect(userId, targetId, now)
        }

        mine?.apply { pressedAt = now } ?: nearbyPressRepository.save(
            NearbyPress(
                user = userRepository.getReferenceById(userId),
                target = userRepository.getReferenceById(targetId),
                pressedAt = now,
            )
        )
        return null
    }

    /** 나와, 나를 차단했거나 내가 차단한 사람은 빼고 준다 */
    private fun findPeople(userId: Long, codes: Set<String>, now: LocalDateTime): List<NearbyPersonRow> {
        if (codes.isEmpty()) return emptyList()
        val people = nearbyPersonRepository.findAllByCodes(codes, since = now - PRESENT_FOR).filter { it.userId != userId }
        if (people.isEmpty()) return emptyList()
        val blocks = userBlockRepository.findAllAmong(people.map { it.userId } + userId)
        return people.filter { person -> blocks.none { it.userId == person.userId && it.blockedId == userId || it.userId == userId && it.blockedId == person.userId } }
    }

    private fun describe(userId: Long, people: List<NearbyPersonRow>, codes: Set<String>, now: LocalDateTime): List<NearbyPersonResponse> {
        if (people.isEmpty()) return emptyList()
        val ids = people.map { it.userId }
        val names = publicProfileService.namesOf(ids)
        val roles = dutySpaceRoleReader.read(ids)
        val wardNames = colleagueReader.readWardNames(userId, ids)
        val friendIds = friendshipRepository.findAllTo(userId, ids).associate { it.otherId to it.friendId }
        val (byMe, toMe) = nearbyPressRepository.findAllAround(userId, since = now - PRESS_LIFETIME).partition { it.userId == userId }
        val pressedByMe = byMe.mapTo(HashSet()) { it.targetId }
        val pressedMe = toMe.mapTo(HashSet()) { it.userId }
        return people.mapNotNull { person ->
            NearbyPersonResponse(
                id = person.id,
                code = if (person.code in codes) person.code else person.previousCode ?: person.code,
                name = names[person.userId] ?: return@mapNotNull null,
                role = roles[person.userId],
                wardName = wardNames[person.userId],
                pressedByMe = person.userId in pressedByMe,
                pressedMe = person.userId in pressedMe,
                friendId = friendIds[person.userId],
            )
        }
    }

    private fun findRooms(hostIds: List<Long>, now: LocalDateTime): List<NearbyRoomResponse> {
        val rooms = if (hostIds.isEmpty()) emptyList() else friendRoomRepository.findOpenByHosts(hostIds, now)
        if (rooms.isEmpty()) return emptyList()
        val names = publicProfileService.namesOf(rooms.map { it.host.id!! })
        val counts = friendRoomMemberRepository.findMembers(rooms.map { it.id!! }).groupingBy { it.roomId }.eachCount()
        return rooms.mapNotNull { room ->
            names[room.host.id!!]?.let { NearbyRoomResponse(room.token, room.name, it, counts[room.id] ?: 0) }
        }
    }

    companion object {
        /** 앱은 3초마다 알린다. 이만큼 소식이 없으면 화면을 닫은 것으로 본다 */
        private val PRESENT_FOR: Duration = Duration.ofSeconds(20)

        /** 알리는 번호를 이만큼마다 바꾼다. 같은 번호를 오래 따라다니며 볼 수 없게 한다 */
        private val CODE_LIFETIME: Duration = Duration.ofMinutes(5)

        /** 누른 채로 화면을 닫지 못하고 꺼진 것은 이만큼 뒤에 없던 일이 된다 */
        private val PRESS_LIFETIME: Duration = Duration.ofMinutes(10)
    }
}
