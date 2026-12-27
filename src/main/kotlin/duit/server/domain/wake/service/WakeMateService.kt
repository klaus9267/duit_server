package duit.server.domain.wake.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.duty.service.DutyReader
import duit.server.domain.friend.repository.FriendRow
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.wake.WakeAlarmSettings
import duit.server.domain.wake.WakeAlarmSettingsReader
import duit.server.domain.wake.dto.WakeMateResponse
import duit.server.domain.wake.dto.WakeMateState
import duit.server.domain.wake.dto.WakeNudgeRequest
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.wake.entity.WakeAlarmKind
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.ward.repository.WardMemberRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 같은 날 같은 근무라 같이 일어나는 사람들. 서로의 근무를 볼 수 있는 병동 사람과 친구 가운데, 둘 다 '같이 일어나기' 를 켜고
 * 그 근무의 알람을 맡긴 사람이다. 일어났는지와 그 시각만 서로 보인다
 */
@Service
@Transactional(readOnly = true)
class WakeMateService(
    private val wakeAlarmRepository: WakeAlarmRepository,
    private val wakeAlarmSettingsReader: WakeAlarmSettingsReader,
    private val wakePeople: WakePeople,
    private val wakeRinger: WakeRinger,
    private val dutyReader: DutyReader,
    private val wardMemberRepository: WardMemberRepository,
    private val friendshipRepository: FriendshipRepository,
    private val userRepository: UserRepository,
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val securityUtil: SecurityUtil,
) {

    /** 병동 사람이 먼저고 그다음이 친구다. 전날 밤에 본 사람이 아침에도 그대로 보이게 순서가 늘 같다 */
    fun getMates(dutyDate: LocalDate, now: LocalDateTime = LocalDateTime.now()): List<WakeMateResponse> {
        val mates = findMates(securityUtil.getCurrentUserId(), dutyDate, now).take(MAX_MATES)
        val nudgeable = findReachable(mates.map(Mate::alarm).filter { it.canNudge(now) })
        return mates.map { (person, alarm) ->
            WakeMateResponse(
                name = person.name,
                friendId = person.friendId,
                wardMemberId = person.wardMemberId,
                state = alarm.stateAt(now),
                awakeAt = alarm.awakeAt?.toEpochMillis(),
                canNudge = person.userId in nudgeable,
            )
        }
    }

    /** 아직 답이 없는 사람의 폰을 한 번 더 울린다. 여럿이 잇따라 눌러도 [NUDGE_INTERVAL] 에 한 번만 울린다 */
    @Transactional
    fun nudge(request: WakeNudgeRequest, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        val mateId = wakePeople.find(userId, request.friendId, request.wardMemberId)
        val alarm = findMates(userId, request.dutyDate, now).find { it.person.userId == mateId }?.alarm
            ?: throw EntityNotFoundException("그날 같이 일어나는 사람이 아닙니다")
        check(alarm.canNudge(now) && mateId in findReachable(listOf(alarm))) { "이미 일어났거나 지금은 깨울 수 없는 사람입니다" }

        if (wakeAlarmRepository.updateNudgedAt(alarm.id!!, now, before = now - NUDGE_INTERVAL) == 0) return
        wakePeople.findClose(mateId, listOf(userId))[userId]?.let { wakeRinger.nudge(alarm, it.name) }
    }

    /** 오늘부터의 근무만 본다. 그 근무는 병동 사람과, 서로 근무를 보여 주는 친구에게 언제나 보인다 */
    private fun findMates(userId: Long, dutyDate: LocalDate, now: LocalDateTime): List<Mate> {
        if (dutyDate < now.toLocalDate()) return emptyList()
        val others = findColleagueIds(userId) + findFriendIds(userId)
        val alarms = wakeAlarmRepository.findAllOf(others + userId, dutyDate, WakeAlarmKind.WAKE).associateBy { it.phone.userId!! }
        if (userId !in alarms || alarms.size == 1) return emptyList()

        val duties = dutyReader.read(alarms.keys, dutyDate, dutyDate).mapValues { (_, days) -> days[dutyDate]?.kind }
        val settings = wakeAlarmSettingsReader.read(alarms.keys)
        fun wakesTogether(id: Long) = (settings[id] ?: WakeAlarmSettings()).wakesTogether
        val myDuty = duties[userId]?.takeIf { WakeAlarmKind.WAKE.isFor(it) && wakesTogether(userId) } ?: return emptyList()

        val mateIds = others.filter { duties[it] == myDuty && wakesTogether(it) && alarms[it]?.isQuietPhone == false }
        val people = wakePeople.findClose(userId, mateIds)
        return mateIds.mapNotNull { id -> people[id]?.let { Mate(it, alarms.getValue(id)) } }
    }

    /** 앞선 알람 때부터 소식이 없어 이 알람도 울리지 않을 폰. 이 알람에 답이 없는 것은 아직 아니다 */
    private val WakeAlarm.isQuietPhone: Boolean
        get() = phone.quietSince?.let { it < ringsAt } ?: false

    private fun findColleagueIds(userId: Long): Set<Long> {
        val ward = wardMemberRepository.findByUser(userId)?.ward ?: return emptySet()
        return wardMemberRepository.findAllByWard(ward.id!!).mapTo(LinkedHashSet()) { it.user.id!! } - userId
    }

    private fun findFriendIds(userId: Long): Set<Long> =
        friendshipRepository.findFriends(userId)
            .filter { it.shares.duty && it.sharesWithMe.duty }
            .sortedByDescending { it.favorite }
            .mapTo(LinkedHashSet(), FriendRow::userId)

    /** [alarms] 가운데 깨우는 알림이 폰에 뜨는 사람 */
    private fun findReachable(alarms: List<WakeAlarm>): Set<Long> {
        if (alarms.isEmpty()) return emptySet()
        val phoneByUser = alarms.associate { it.phone.userId!! to it.phone.loginDevice.id!! }
        val withToken = userDeviceTokenRepository.findAllOfLoginDevices(phoneByUser.keys)
            .filter { phoneByUser[it.userId] == it.loginDeviceId }
            .mapTo(HashSet()) { it.userId }
        return userRepository.findPushSettings(phoneByUser.keys).filter { it.push == true && it.userId in withToken }.mapTo(HashSet()) { it.userId }
    }

    private fun WakeAlarm.stateAt(now: LocalDateTime): WakeMateState = when {
        awakeAt != null -> WakeMateState.AWAKE
        now < ringsAt -> WakeMateState.BEFORE_ALARM
        else -> WakeMateState.NO_ANSWER
    }

    private fun WakeAlarm.canNudge(now: LocalDateTime): Boolean =
        stateAt(now) == WakeMateState.NO_ANSWER && now < ringsAt + NUDGES_FOR

    private data class Mate(val person: ClosePerson, val alarm: WakeAlarm)

    companion object {
        const val MAX_MATES = 3
        val NUDGE_INTERVAL: Duration = Duration.ofMinutes(1)

        /** 이만큼 지나면 이미 출근한 뒤다 */
        private val NUDGES_FOR: Duration = Duration.ofHours(3)
    }
}
