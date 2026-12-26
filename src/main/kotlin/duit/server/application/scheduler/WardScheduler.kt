package duit.server.application.scheduler

import duit.server.domain.common.lease.SchedulerLeaseService
import duit.server.domain.ward.service.WardCleanupService
import duit.server.domain.ward.service.WardRosterFiller
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration

/** 사람들의 달력에 옮기지 못하고 남은 병동 근무표를 이어서 옮기고, 쓰지 않는 병동과 오래된 근무표를 매일 지운다 */
@Component
@EnableScheduling
@Profile("prod")
class WardScheduler(
    private val wardRosterFiller: WardRosterFiller,
    private val wardCleanupService: WardCleanupService,
    private val leaseService: SchedulerLeaseService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "20 */5 * * * *", zone = "Asia/Seoul")
    fun fillLeft() {
        try {
            leaseService.runExclusively(FILL_LEASE, FILL_LEASE_DURATION) { wardRosterFiller.retryLeft() }
        } catch (e: Exception) {
            logger.error("남은 병동 근무표를 달력에 옮기지 못했다", e)
        }
    }

    @Scheduled(cron = "0 58 4 * * *", zone = "Asia/Seoul")
    fun deleteUnused() {
        try {
            val deleted = wardCleanupService.deleteUnused()
            if (deleted > 0) logger.info("쓰지 않는 병동과 오래된 근무표 {}건 삭제", deleted)
        } catch (e: Exception) {
            logger.error("쓰지 않는 병동과 오래된 근무표 삭제 실패", e)
        }
    }

    companion object {
        private const val FILL_LEASE = "ward-roster-fill"
        private val FILL_LEASE_DURATION: Duration = Duration.ofMinutes(5)
    }
}
