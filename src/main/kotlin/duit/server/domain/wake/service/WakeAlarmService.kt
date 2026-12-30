package duit.server.domain.wake.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import duit.server.application.security.DeviceSession
import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.common.extensions.toLocalDateTime
import duit.server.domain.device.repository.LoginDeviceRepository
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.service.SyncLedger
import duit.server.domain.wake.dto.WakeAlarmResponse
import duit.server.domain.wake.dto.WakeAlarmsRequest
import duit.server.domain.wake.dto.WakeAlarmsResponse
import duit.server.domain.wake.dto.WakeAnswerRequest
import duit.server.domain.wake.dto.WakePhoneCheck
import duit.server.domain.wake.dto.WakePhoneResponse
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.wake.entity.WakeAlarmKey
import duit.server.domain.wake.entity.WakePhone
import duit.server.domain.wake.repository.WakeAlarmRepository
import duit.server.domain.wake.repository.WakePhoneRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/** 폰이 맡긴 알람과, 일어났다는 답 */
@Service
@Transactional(readOnly = true)
class WakeAlarmService(
    private val wakePhoneRepository: WakePhoneRepository,
    private val wakeAlarmRepository: WakeAlarmRepository,
    private val loginDeviceRepository: LoginDeviceRepository,
    private val syncLedger: SyncLedger,
    private val wakeRinger: WakeRinger,
    private val wakeNotices: WakeNotices,
    private val transactionTemplate: TransactionTemplate,
    private val objectMapper: ObjectMapper,
    private val securityUtil: SecurityUtil,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    fun getAlarms(now: LocalDateTime = LocalDateTime.now()): WakeAlarmsResponse {
        val userId = securityUtil.getCurrentUserId()
        val phone = wakePhoneRepository.findSignedIn(userId) ?: return WakeAlarmsResponse.NONE
        val today = now.toLocalDate()
        return WakeAlarmsResponse(
            phone = WakePhoneResponse.from(
                phone = phone,
                // 어제 나이트에 들어갔으면 나이트 뒤의 알람은 오늘 울린다
                upToDate = !wakePhoneRepository.isUnconfirmed(userId, from = today.minusDays(1), to = today.plusDays(DAYS_IN_VIEW)),
                check = phone.checkJson?.let { objectMapper.readValue<WakePhoneCheck>(it) },
            ),
            alarms = wakeAlarmRepository.findAllSince(userId, now - RECENT).map(WakeAlarmResponse::from),
        )
    }

    /** 폰이 울리기로 한 알람을 통째로 맡는다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun replace(request: WakeAlarmsRequest, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        val device = securityUtil.getCurrentDevice()
        val alarms = request.ringsAtByKey(now)
        require(loginDeviceRepository.findByIdOrThrow(device.deviceId).platform.isPhone) { "알람은 폰에서만 맡길 수 있습니다" }

        transactionTemplate.executeRetryingDeadlock {
            wakePhoneRepository.insertIfAbsent(userId, device.deviceId, device.sessionNo, now)
            wakePhoneRepository.findForUpdate(userId)?.let { replace(it, device, request, alarms, now) }
        }
    }

    private fun replace(
        phone: WakePhone,
        device: DeviceSession,
        request: WakeAlarmsRequest,
        alarms: Map<WakeAlarmKey, LocalDateTime>,
        now: LocalDateTime,
    ) {
        val userId = phone.userId!!
        val revision = syncLedger.revisionOf(userId, SyncCursor.parseOrNull(request.cursor))
        // 먼저 보낸 요청이 늦게 도착했다. 더 새로운 근무로 맞춘 알람을 이미 맡고 있다
        if (phone.isSignedIn && revision != null && revision < phone.confirmedRevision) return

        val saved = wakeAlarmRepository.findAllByUser(userId).associateBy(WakeAlarm::key)
        // 폰이 울린 뒤에 목록에서 뺀 것은 아직 답을 기다린다. 그 폰이 로그아웃했으면 답할 폰이 없다
        val sentAt = request.sentAt.toLocalDateTime()
        val dropped = saved.values.filter { it.key !in alarms && it.awakeAt == null && (it.ringsAt > sentAt || !phone.isSignedIn) }
        wakeAlarmRepository.deleteAllByIdInBatch(dropped.map { it.id!! })
        alarms.forEach { (key, ringsAt) ->
            val alarm = saved[key]
            when {
                alarm != null -> alarm.moveTo(ringsAt, now)
                ringsAt > now -> wakeAlarmRepository.save(WakeAlarm(phone = phone, dutyDate = key.dutyDate, kind = key.kind, ringsAt = ringsAt))
            }
        }
        phone.confirm(
            loginDevice = loginDeviceRepository.getReferenceById(device.deviceId),
            sessionNo = device.sessionNo,
            revision = revision ?: 0,
            checkJson = request.check?.let(objectMapper::writeValueAsString),
            now = now,
        )
    }

    private fun WakeAlarmsRequest.ringsAtByKey(now: LocalDateTime): Map<WakeAlarmKey, LocalDateTime> {
        val ringsAtByKey = alarms.associate { WakeAlarmKey(it.dutyDate, it.kind) to it.ringsAt.toLocalDateTime() }
        require(ringsAtByKey.size == alarms.size) { "같은 날 같은 종류의 알람이 두 번 들어 있습니다" }
        ringsAtByKey.forEach { (key, ringsAt) ->
            require(ringsAt <= now.plusDays(MAX_DAYS_AHEAD)) { "알람은 ${MAX_DAYS_AHEAD}일 앞까지 맡길 수 있습니다" }
            require(ringsAt.toLocalDate() in key.dutyDate.minusDays(1)..key.dutyDate.plusDays(2)) { "${key.dutyDate} 근무의 알람이 다른 날에 울립니다" }
        }
        return ringsAtByKey
    }

    /** 일어났다고 답한다. 어느 기기에서든 할 수 있고, 처음 답한 것만 남는다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun answer(request: WakeAnswerRequest, now: LocalDateTime = LocalDateTime.now()) {
        val userId = securityUtil.getCurrentUserId()
        // 없는 행을 잠그면 다른 사람의 insert 까지 막는다
        if (!wakePhoneRepository.existsById(userId)) return
        val alertedHelperId = transactionTemplate.executeRetryingDeadlock { answer(userId, request, now) }
        if (alertedHelperId != null) tellHelper(userId, alertedHelperId)
    }

    /** @return 답이 없다고 조금 전에 알려 준 사람. 이제 전화하지 않아도 된다고 알려야 한다 */
    private fun answer(userId: Long, request: WakeAnswerRequest, now: LocalDateTime): Long? {
        val phone = wakePhoneRepository.findForUpdate(userId) ?: return null
        val alarm = wakeAlarmRepository.findByKey(userId, request.dutyDate, request.kind) ?: return null
        // 앞의 시각에 답한 것이 늦게 왔다. 새 시각으로 옮긴 알람은 그대로 울려야 한다
        if (alarm.ringsAt > now && alarm.ringsAt != request.ringsAt.toLocalDateTime()) return null
        val earliest = alarm.ringsAt - RECENT
        check(now > earliest) { "아직 울릴 때가 아닌 알람입니다" }
        if (!alarm.answer(request.awakeAt?.toLocalDateTime()?.coerceIn(earliest, now) ?: now)) return null
        phone.forgetSilence()
        wakeRinger.hush(alarm, answeredBy = securityUtil.getCurrentDeviceOrNull()?.deviceId)
        return alarm.alertedHelperId?.takeIf { now < alarm.checkedAt!! + HELPER_WAITS_FOR }
    }

    /** 알리지 못해도 일어난 것은 이미 적었다. 받는 사람이 그사이 탈퇴했을 수 있다 */
    private fun tellHelper(userId: Long, helperId: Long) = try {
        transactionTemplate.executeWithoutResult { wakeNotices.answered(userId, helperId) }
    } catch (e: Exception) {
        logger.warn("일어났다고 알리지 못했다 - helperId: {}", helperId, e)
    }

    private fun Long.toLocalDateTime(): LocalDateTime = Instant.ofEpochMilli(this).toLocalDateTime()

    companion object {
        /** 울린 알람을 이만큼은 함께 보여 주고, 이만큼 앞의 알람에는 미리 일어났다고 답할 수 있다 */
        val RECENT: Duration = Duration.ofHours(12)

        /** 답이 없다는 알림을 받은 사람이 아직 그 일을 마음에 두고 있을 동안 */
        private val HELPER_WAITS_FOR: Duration = Duration.ofHours(3)
        private const val MAX_DAYS_AHEAD = 62L

        /** 폰이 알람을 맞춰 두는 앞날 */
        private const val DAYS_IN_VIEW = 31L
    }
}
