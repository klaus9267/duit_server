package duit.server.domain.wake.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.friend.repository.UserBlockRepository
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.wake.dto.MyWakeHelperResponse
import duit.server.domain.wake.dto.WakeAlertResponse
import duit.server.domain.wake.dto.WakeHelperRequest
import duit.server.domain.wake.dto.WakeHelperResponse
import duit.server.domain.wake.dto.WakeHelperState
import duit.server.domain.wake.dto.WakeRequestResponse
import duit.server.domain.wake.entity.WakeHelper
import duit.server.domain.wake.repository.LostHelper
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.wake.repository.WakeHelperRepository
import duit.server.domain.wake.repository.WakePhoneRepository
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/** 알람에 답이 없으면 깨워 달라고 부탁하고, 부탁을 받아 준다 */
@Service
@Transactional(readOnly = true)
class WakeHelperService(
    private val wakeHelperRepository: WakeHelperRepository,
    private val wakePhoneRepository: WakePhoneRepository,
    private val wakeAlarmRepository: WakeAlarmRepository,
    private val wakePeople: WakePeople,
    private val wakeNotices: WakeNotices,
    private val userRepository: UserRepository,
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val userBlockRepository: UserBlockRepository,
    private val peopleTransaction: PeopleTransaction,
    private val securityUtil: SecurityUtil,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    fun getHelper(): MyWakeHelperResponse {
        val userId = securityUtil.getCurrentUserId()
        return MyWakeHelperResponse(wakeHelperRepository.findChosen(userId)?.let(::describe))
    }

    /** 깨워 달라고 부탁한다. 앞서 다른 사람에게 한 부탁은 거둔다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun choose(request: WakeHelperRequest, now: LocalDateTime = LocalDateTime.now()): MyWakeHelperResponse {
        val userId = securityUtil.getCurrentUserId()
        val helperId = wakePeople.find(userId, request.friendId, request.wardMemberId)
        return peopleTransaction.run(listOf(userId, helperId)) {
            check(!userBlockRepository.hasBlocked(userId, helperId)) { "차단한 사람입니다. 먼저 차단을 풀어 주세요" }
            // 번호를 찾은 뒤에 친구를 끊었거나 병동을 나갔을 수 있다
            val helper = wakePeople.findKnown(userId, listOf(helperId))[helperId]
                ?: throw EntityNotFoundException("이미 친구나 같은 병동 사람이 아닙니다")

            val chosen = choose(userId, helperId, now)
            // 깨워 주기로 한 뒤에 나를 차단한 사람이면, 처음 부탁한 것처럼 기다리는 중으로 보인다
            if (helper.blocksMe) chosen.forgetAcceptance()
            if (chosen.isActive) forgetSilence(userId)
            if (chosen.takeNotice(now)) wakeNotices.asked(userId, helperId, now)
            MyWakeHelperResponse(describe(chosen))
        }
    }

    private fun choose(userId: Long, helperId: Long, now: LocalDateTime): WakeHelper {
        wakeHelperRepository.findChosen(userId)?.takeIf { it.helper?.id != helperId }?.release(now)
        return wakeHelperRepository.findByPair(userId, helperId)?.apply { choose(now) } ?: wakeHelperRepository.save(
            WakeHelper(user = userRepository.getReferenceById(userId), helper = userRepository.getReferenceById(helperId), requestedAt = now)
        )
    }

    /** 부탁을 거둔다. 상대에게 알리지 않는다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun release(now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        peopleTransaction.run(listOf(userId)) { wakeHelperRepository.findChosen(userId)?.release(now) ?: Unit }
    }

    /** 나에게 깨워 달라고 한 사람들 */
    fun getRequests(now: LocalDateTime = LocalDateTime.now()): List<WakeRequestResponse> {
        val helperId = securityUtil.getCurrentUserId()
        val requests = wakeHelperRepository.findAsked(helperId)
        if (requests.isEmpty()) return emptyList()

        val userIds = requests.map { it.user.id!! }
        val people = wakePeople.findClose(helperId, userIds)
        val lastAlerts = wakeAlarmRepository.findAlerts(userIds, helperId, since = now - WakeAlarmService.RECENT).associateBy { it.userId }
        return requests.mapNotNull { request ->
            val person = people[request.user.id] ?: return@mapNotNull null
            WakeRequestResponse(
                id = request.id!!,
                name = person.name,
                accepted = request.isActive,
                lastAlert = lastAlerts[person.userId]?.let { WakeAlertResponse(it.alertedAt.toEpochMillis(), it.awakeAt?.toEpochMillis()) },
            )
        }
    }

    /** 깨워 주기로 한다. 방금 거절한 것도 되돌릴 수 있다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun accept(requestId: Long, now: LocalDateTime = LocalDateTime.now()) {
        val helperId = securityUtil.getCurrentUserId()
        val userId = wakeHelperRepository.findRequesterId(helperId, requestId) ?: throw goneRequest()
        peopleTransaction.run(listOf(userId, helperId)) {
            val request = wakeHelperRepository.findByIdOrNull(requestId)?.takeIf { it.chosen } ?: throw goneRequest()
            if (userId !in wakePeople.findClose(helperId, listOf(userId))) throw goneRequest()
            if (request.accept(now)) {
                forgetSilence(userId)
                wakeNotices.accepted(userId, helperId, now)
            }
        }
    }

    /** 깨워 줄 사람이 새로 생겼다. 그 전에 답이 없던 것은 그 사람이 들은 적이 없으므로, 다음에 답이 없으면 알린다 */
    private fun forgetSilence(userId: Long) {
        // 없는 행을 잠그면 다른 사람의 insert 까지 막는다
        if (wakePhoneRepository.existsById(userId)) wakePhoneRepository.findForUpdate(userId)?.forgetSilence()
    }

    /**
     * 부탁을 거절하거나, 깨워 주기로 한 것을 그만둔다. 거절은 상대에게 알리지 않는다. 이미 없는 부탁이면 그대로 끝낸다.
     *
     * 그만둔 부탁은 지우고, 다시 부탁받으면 번호가 달라진다. 그만둔다는 요청이 늦게 한 번 더 와도 새 부탁을 거절하지 않는다
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun decline(requestId: Long, now: LocalDateTime = LocalDateTime.now()) {
        val helperId = securityUtil.getCurrentUserId()
        val userId = wakeHelperRepository.findRequesterId(helperId, requestId) ?: return
        peopleTransaction.run(listOf(userId, helperId)) {
            val request = wakeHelperRepository.findByIdOrNull(requestId) ?: return@run
            if (request.acceptedAt == null) return@run request.decline(now)
            // 상대가 이미 거둔 부탁이면 알릴 것이 없다. 그사이 모르는 사이가 됐으면 저녁에 알리고 지운다 ([endLost])
            if (!request.chosen || wakeNotices.ended(userId, helperId)) wakeHelperRepository.delete(request)
        }
    }

    /**
     * 깨워 주기로 한 사람에게 이제 알릴 수 없는 부탁을 끝내고, 모르고 자지 않게 부탁한 사람에게 알린다. 저녁마다 부른다.
     *
     * 친구를 끊거나 차단한 그 자리에서 알리지는 않는다. 앱은 상대에게 알림이 가지 않는다고 말하고, 잘못 눌렀으면 바로 되돌리게 한다
     */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun endLost() = wakeHelperRepository.findLost().forEach { lost ->
        try {
            peopleTransaction.run(listOfNotNull(lost.userId, lost.helperId)) { end(lost) }
        } catch (e: Exception) {
            logger.error("깨워 줄 사람이 없어졌다고 알리지 못했다 - requestId: {}", lost.id, e)
        }
    }

    private fun end(lost: LostHelper) {
        val request = wakeHelperRepository.findByIdOrNull(lost.id)?.takeIf { it.isActive } ?: return
        // 찾은 뒤에 다시 친구가 됐거나 차단을 풀었을 수 있다
        if (lost.helperId != null && lost.helperId in wakePeople.findClose(lost.userId, listOf(lost.helperId))) return

        wakeHelperRepository.delete(request)
        // 내가 차단한 사람이면 깨워 주지 않을 것을 안다
        val blockedByMe = lost.helperId != null && userBlockRepository.hasBlocked(lost.userId, lost.helperId)
        if (!blockedByMe) wakeNotices.lost(lost.userId)
    }

    /** 부탁한 사람에게 보이는 모습. 이제 모르는 사이거나 내가 차단한 사람이면 null */
    private fun describe(request: WakeHelper): WakeHelperResponse? {
        val helperId = request.helper?.id ?: return null
        val person = wakePeople.findKnown(request.user.id!!, listOf(helperId))[helperId] ?: return null
        // 깨워 주기로 한 뒤에 나를 차단했다. 기다리는 중으로 되돌아가면 차단한 것이 드러나므로 부탁이 없어진 것으로 보인다
        if (request.isActive && person.blocksMe) return null
        return WakeHelperResponse(
            name = person.name,
            friendId = person.friendId,
            wardMemberId = person.wardMemberId,
            state = when {
                !request.isActive -> WakeHelperState.WAITING
                !canReach(helperId) -> WakeHelperState.UNREACHABLE
                else -> WakeHelperState.ACCEPTED
            },
        )
    }

    /** 답이 없다는 알림이 그 사람의 폰에 뜨는지 */
    private fun canReach(helperId: Long): Boolean =
        userRepository.findPushSettings(listOf(helperId)).any { it.push == true } &&
            userDeviceTokenRepository.findAllOfLoginDevices(listOf(helperId)).isNotEmpty()

    private fun goneRequest() = EntityNotFoundException("없거나 이미 거둔 부탁입니다")
}
