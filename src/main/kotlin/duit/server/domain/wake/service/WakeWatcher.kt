package duit.server.domain.wake.service

import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.duty.service.DutyReader
import duit.server.domain.wake.WakeAlarmSettingsReader
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.wake.entity.WakePhone
import duit.server.domain.wake.repository.UnansweredAlarm
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.wake.repository.WakeHelperRepository
import duit.server.domain.wake.repository.WakePhoneRepository
import org.slf4j.LoggerFactory
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.LocalDateTime

/**
 * 알람이 울리고 [NO_ANSWER_AFTER] 이 지나도 일어났다는 답이 없는 사람을 챙긴다. 태블릿을 대신 울리고, 깨워 주기로 한 사람에게 알린다.
 *
 * 폰의 인터넷이 끊겨 답이 오지 못했을 수도 있으므로 '늦잠' 이 아니라 '아직 답이 없다' 고만 알린다.
 * 알람 하나를 한 번만 살피므로 서버 두 대가 함께 돌아도 두 번 알리지 않는다
 */
@Service
class WakeWatcher(
    private val wakePhoneRepository: WakePhoneRepository,
    private val wakeAlarmRepository: WakeAlarmRepository,
    private val wakeHelperRepository: WakeHelperRepository,
    private val wakeAlarmSettingsReader: WakeAlarmSettingsReader,
    private val wakeNotices: WakeNotices,
    private val wakeRinger: WakeRinger,
    private val dutyReader: DutyReader,
    private val transactionTemplate: TransactionTemplate,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /** 살필 때가 된 알람. 서버가 멈춰 [GIVE_UP_AFTER] 이 지난 것은 이제 깨워도 늦었으므로 그냥 둔다 */
    fun findUnanswered(now: LocalDateTime): List<UnansweredAlarm> =
        wakeAlarmRepository.findUnanswered(from = now - GIVE_UP_AFTER, until = now - NO_ANSWER_AFTER)

    /** 한 사람의 것이 실패해도 나머지는 살핀다. 실패한 것은 다음에 다시 살핀다 */
    fun check(alarms: List<UnansweredAlarm>, now: LocalDateTime) = alarms.forEach { alarm ->
        try {
            transactionTemplate.executeRetryingDeadlock { check(alarm, now) }
        } catch (e: Exception) {
            logger.error("답이 없는 알람을 챙기지 못했다 - alarmId: {}", alarm.id, e)
        }
    }

    private fun check(unanswered: UnansweredAlarm, now: LocalDateTime) {
        val phone = wakePhoneRepository.findForUpdate(unanswered.userId)?.takeIf { it.isSignedIn } ?: return
        // 잠그는 사이에 일어났거나, 근무가 바뀌어 알람을 옮겼을 수 있다
        val alarm = wakeAlarmRepository.findByIdOrNull(unanswered.id)?.takeIf { it.isWaiting(now) } ?: return

        // 근무가 없어지거나 바뀌었는데 폰이 아직 모르고 울린 알람이면 깨울 까닭이 없다
        val duty = dutyReader.read(listOf(unanswered.userId), alarm.dutyDate, alarm.dutyDate)[unanswered.userId]?.get(alarm.dutyDate)
        val isNeeded = duty != null && alarm.kind.isFor(duty.kind)
        alarm.check(
            alertedHelperId = if (isNeeded && alarm.kind.isBeforeWork) alertHelper(phone, alarm, now) else null,
            rangTablet = isNeeded && ringsOnTablet(unanswered.userId) && wakeRinger.ringTablets(alarm),
            now = now,
        )
    }

    private fun WakeAlarm.isWaiting(now: LocalDateTime): Boolean =
        awakeAt == null && checkedAt == null && ringsAt <= now - NO_ANSWER_AFTER

    /**
     * 깨워 주기로 한 사람에게 알린다. 앞서 답이 없던 때부터 폰이 조용하면 앱을 지웠을 수 있으므로, 날마다 전화하게 하지 않는다
     * @return 알려 준 사람의 회원 번호. 알리지 않았으면 null
     */
    private fun alertHelper(phone: WakePhone, alarm: WakeAlarm, now: LocalDateTime): Long? {
        val wasQuiet = phone.quietSince != null
        phone.missAnswer(now)
        if (wasQuiet) return null

        val userId = phone.userId!!
        val request = wakeHelperRepository.findChosen(userId)?.takeIf { it.isActive } ?: return null
        return request.helper?.id?.takeIf { wakeNotices.noAnswer(userId, it, request.id!!, alarm) }
    }

    private fun ringsOnTablet(userId: Long): Boolean =
        wakeAlarmSettingsReader.read(listOf(userId))[userId]?.ringsOnTablet ?: false

    companion object {
        /** 폰의 예비 알람(5분, 12분 뒤) 사이다 */
        val NO_ANSWER_AFTER: Duration = Duration.ofMinutes(10)
        val GIVE_UP_AFTER: Duration = Duration.ofHours(1)
    }
}
