package duit.server.application.scheduler

import duit.server.domain.wake.service.WakeCleanupService
import duit.server.domain.wake.service.WakeHelperService
import duit.server.domain.wake.service.WakeReminderService
import duit.server.domain.wake.service.WakeWatcher
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

/** 근무에 맞춘 알람을 폰 밖에서 챙긴다 */
@Component
@EnableScheduling
@Profile("prod")
class WakeScheduler(
    private val wakeWatcher: WakeWatcher,
    private val wakeReminderService: WakeReminderService,
    private val wakeHelperService: WakeHelperService,
    private val wakeCleanupService: WakeCleanupService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    /** 이때부터 거르지 않고 살피고 있다 */
    private var steadySince: LocalDateTime? = null
    private var lastCheckedAt: LocalDateTime? = null

    /** 알람은 대개 정각이나 5분에 울리므로, 10분이 지난 것을 그 분의 처음에 바로 본다 */
    @Scheduled(cron = "5 * * * * *", zone = "Asia/Seoul")
    fun checkUnanswered() = checkUnanswered(LocalDateTime.now())

    /**
     * 서버나 DB 가 멈춰 있는 동안 일어난 사람의 답은 폰에 쌓여 있다가 다시 켜진 뒤에 들어온다.
     * 그래서 켜진 뒤나 한동안 살피지 못한 뒤에는 [SETTLES_FOR] 만큼 기다렸다가 살핀다
     */
    @Synchronized
    internal fun checkUnanswered(now: LocalDateTime) {
        try {
            val unanswered = wakeWatcher.findUnanswered(now)
            val since = steadySince?.takeIf { now < lastCheckedAt!! + MAX_GAP } ?: now
            steadySince = since
            lastCheckedAt = now
            if (now >= since + SETTLES_FOR) wakeWatcher.check(unanswered, now)
        } catch (e: Exception) {
            steadySince = null
            logger.error("답이 없는 알람을 살피지 못했다", e)
        }
    }

    @Scheduled(cron = "0 */10 20-23 * * *", zone = "Asia/Seoul")
    fun remindUnconfirmed() {
        try {
            wakeReminderService.remindUnconfirmed()
        } catch (e: Exception) {
            logger.error("내일 알람을 확인하지 못한 폰을 찾지 못했다", e)
        }
    }

    @Scheduled(cron = "30 */10 20-23 * * *", zone = "Asia/Seoul")
    fun endLostHelpers() {
        try {
            wakeHelperService.endLost()
        } catch (e: Exception) {
            logger.error("이제 깨워 줄 수 없는 사람을 찾지 못했다", e)
        }
    }

    @Scheduled(cron = "0 47 4 * * *", zone = "Asia/Seoul")
    fun deleteOld() {
        try {
            val deleted = wakeCleanupService.deleteOld()
            if (deleted > 0) logger.info("지난 알람과 부탁 {}건 삭제", deleted)
        } catch (e: Exception) {
            logger.error("지난 알람과 부탁 삭제 실패", e)
        }
    }

    companion object {
        val SETTLES_FOR: Duration = Duration.ofMinutes(5)

        /** 1분마다 살피므로 한 번 거른 것까지는 멈춘 것으로 보지 않는다 */
        val MAX_GAP: Duration = Duration.ofMinutes(3)
    }
}
