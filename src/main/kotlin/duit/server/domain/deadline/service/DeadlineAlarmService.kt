package duit.server.domain.deadline.service

import duit.server.domain.common.lease.SchedulerLeaseService
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.deadline.entity.DeadlineAlarmRun
import duit.server.domain.deadline.repository.DeadlineAlarmRunRepository
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.infrastructure.external.discord.DiscordService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap

/**
 * 북마크한 행사·채용공고·봉사의 마감과 접수 시작, 지원한 곳의 발표와 면접을 하루 세 번([DeadlineAlarmPreference.HOURS]) 알린다.
 *
 * - 부를 때마다 오늘 지난 회차 중 끝내지 않은 것을 차례로 한다. 제시각에 서버가 꺼져 있었어도 켜지면 그날 안에 보낸다.
 *   밤에는 보내지 않는다. 그날을 넘긴 회차는 알릴 때를 놓친 것이라 하지 않는다.
 * - 여러 서버(블루그린 배포 중 두 컨테이너)가 함께 돌지 않게 DB 임대를 잡고 돈다.
 * - 사용자 [USERS_PER_TRANSACTION] 명마다 따로 커밋한다. 한 묶음이 실패해도 나머지는 보내고, 회차를 끝낸 것으로 적지 않는다.
 *   다음 실행이 남은 사람에게만 보낸다 ([DeadlineAlarmPlanner]).
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DeadlineAlarmService(
    private val leaseService: SchedulerLeaseService,
    private val runRepository: DeadlineAlarmRunRepository,
    private val planner: DeadlineAlarmPlanner,
    private val writer: DeadlineAlarmWriter,
    private val discordService: DiscordService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** 실패를 Discord 로 알린 회차. 몇 분마다 다시 하므로 회차마다 한 번만 알린다 */
    private val reportedSlots: MutableSet<LocalDateTime> = ConcurrentHashMap.newKeySet()

    fun sendDueSlots(clock: Clock = Clock.systemDefaultZone()) {
        if (unfinishedSlots(clock).isEmpty()) return
        val acquired = leaseService.runExclusively(LEASE_NAME, LEASE_DURATION) {
            // 임대를 잡기 직전에 다른 서버가 끝냈을 수 있어 다시 본다
            for (slotAt in unfinishedSlots(clock)) {
                if (!send(slotAt, clock)) break
            }
        }
        if (!acquired) log.info("다른 서버가 마감 알림을 보내는 중이라 건너뜀")
    }

    private fun unfinishedSlots(clock: Clock): List<LocalDateTime> {
        val now = LocalDateTime.now(clock)
        if (isTooLate(now)) return emptyList()
        val passed = DeadlineAlarmPreference.HOURS.map { now.toLocalDate().atTime(it, 0) }.filter { it <= now }
        if (passed.isEmpty()) return emptyList()
        val finished = runRepository.findAllById(passed).map(DeadlineAlarmRun::slotAt).toSet()
        return passed - finished
    }

    /** @return 다음 회차로 넘어가도 되면 true */
    private fun send(slotAt: LocalDateTime, clock: Clock): Boolean {
        try {
            val plan = planner.planSlot(slotAt, LocalDateTime.now(clock))
            val failures = mutableListOf<Exception>()
            for (drafts in plan.drafts.groupBy { it.alarm.userId }.values.chunked(USERS_PER_TRANSACTION)) {
                val now = LocalDateTime.now(clock)
                if (isTooLate(now) || !leaseService.tryAcquire(LEASE_NAME, LEASE_DURATION)) {
                    log.warn("마감 알림 {} 회차 멈춤 (밤이 되었거나 다른 서버가 이어받음)", slotAt)
                    return false
                }
                try {
                    writer.raise(drafts.flatten(), now)
                } catch (e: Exception) {
                    log.error("마감 알림 {} 회차에서 사용자 {}명에게 보내지 못함", slotAt, drafts.size, e)
                    failures += e
                }
            }
            failures.firstOrNull()?.let { throw it }
            writer.finish(slotAt, plan.total, LocalDateTime.now(clock))
            log.info("마감 알림 {} 회차 완료: {}건", slotAt, plan.total)
        } catch (e: Exception) {
            log.error("마감 알림 {} 회차 실패 - 다음 실행에서 남은 것을 보낸다", slotAt, e)
            report(slotAt, e)
        }
        return true
    }

    private fun isTooLate(now: LocalDateTime): Boolean = now.toLocalTime() >= PushQuietHours.START

    private fun report(slotAt: LocalDateTime, e: Exception) {
        reportedSlots.removeIf { it.toLocalDate() < slotAt.toLocalDate() }
        if (!reportedSlots.add(slotAt)) return
        discordService.sendServerErrorNotification(
            errorCode = "DEADLINE_ALARM_ERROR",
            message = e.message ?: "Unknown error",
            path = "DeadlineAlarm/$slotAt",
            timestamp = LocalDateTime.now(),
            exception = e,
        )
    }

    companion object {
        private const val LEASE_NAME = "deadline-alarm"

        /** 묶음 하나를 보내는 시간보다 넉넉하게. 서버가 도중에 죽으면 이만큼 지난 뒤 다른 서버가 이어서 한다 */
        private val LEASE_DURATION: Duration = Duration.ofMinutes(5)
        private const val USERS_PER_TRANSACTION = 500
    }
}
