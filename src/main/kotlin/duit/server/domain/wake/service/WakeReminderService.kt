package duit.server.domain.wake.service

import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.service.DutyReader
import duit.server.domain.wake.WakeAlarmSettings
import duit.server.domain.wake.WakeAlarmSettingsReader
import duit.server.domain.wake.entity.WakePhone
import duit.server.domain.wake.repository.UnconfirmedPhone
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.wake.repository.WakePhoneRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 태블릿이나 병동에서 바뀐 근무를 폰이 모르는 채로 밤이 되면, 폰에서 앱을 한 번 열어 달라고 알린다.
 * 바뀐 근무는 앱을 열지 않아도 폰이 받아 가지만, 폰이 절전 중이거나 앱을 강제로 껐으면 받지 못한다
 */
@Service
class WakeReminderService(
    private val wakePhoneRepository: WakePhoneRepository,
    private val wakeAlarmRepository: WakeAlarmRepository,
    private val wakeAlarmSettingsReader: WakeAlarmSettingsReader,
    private val wakeNotices: WakeNotices,
    private val dutyReader: DutyReader,
    private val transactionTemplate: TransactionTemplate,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /** 한 사람에게 하룻밤에 한 번, 폰이 답할 때까지 [WakePhone.MAX_REMINDERS] 번만 알린다 */
    fun remindUnconfirmed(now: LocalDateTime = LocalDateTime.now()) {
        val today = now.toLocalDate()
        wakePhoneRepository.findUnconfirmed(today, WakePhone.MAX_REMINDERS, from = today, to = today.plusDays(1)).forEach { phone ->
            try {
                transactionTemplate.executeRetryingDeadlock { remind(phone, now) }
            } catch (e: Exception) {
                logger.error("내일 알람을 확인하지 못했다고 알리지 못했다 - userId: {}", phone.userId, e)
            }
        }
    }

    private fun remind(unconfirmed: UnconfirmedPhone, now: LocalDateTime) {
        val phone = wakePhoneRepository.findForUpdate(unconfirmed.userId)
            // 잠그는 사이에 폰이 알람을 다시 맡겼으면 받은 번호가 달라져 있다
            ?.takeIf { it.isSignedIn && it.confirmedRevision == unconfirmed.confirmedRevision } ?: return
        if (ringsTomorrow(unconfirmed.userId, now) && phone.remindUnconfirmed(now)) wakeNotices.unconfirmed(unconfirmed.userId)
    }

    /** 폰이 내일 울리려고 하거나, 지금 근무대로라면 내일 울려야 한다 */
    private fun ringsTomorrow(userId: Long, now: LocalDateTime): Boolean {
        val tomorrow = now.toLocalDate().plusDays(1)
        val hasAlarm = wakeAlarmRepository.findAllSince(userId, now).any { it.ringsAt.toLocalDate() == tomorrow && it.awakeAt == null }
        return hasAlarm || needsAlarm(userId, tomorrow)
    }

    private fun needsAlarm(userId: Long, date: LocalDate): Boolean {
        val settings = wakeAlarmSettingsReader.read(listOf(userId))[userId] ?: WakeAlarmSettings()
        val duties = dutyReader.read(listOf(userId), date.minusDays(1), date)[userId].orEmpty()
        // 나이트 뒤의 알람은 나이트에 들어간 다음 날 울린다
        val afterNight = duties[date.minusDays(1)]?.kind == DutyKind.NIGHT && settings.ringsAfterNight()
        return afterNight || duties[date]?.let { settings.ringsFor(it.kind) } == true
    }
}
