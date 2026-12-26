package duit.server.application.scheduler

import duit.server.domain.common.lease.SchedulerLeaseService
import duit.server.domain.plus.service.PlusSubscriptionService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration

/** 갱신할 때가 됐거나 스토어가 바뀌었다고 알린 구독을 스토어에 다시 묻는다 */
@Component
@EnableScheduling
@Profile("prod")
class PlusCheckScheduler(
    private val plusSubscriptionService: PlusSubscriptionService,
    private val leaseService: SchedulerLeaseService,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "40 * * * * *", zone = "Asia/Seoul")
    fun checkDue() {
        try {
            leaseService.runExclusively(LEASE, LEASE_DURATION) { plusSubscriptionService.checkDue() }
        } catch (e: Exception) {
            logger.error("구독을 스토어에 다시 묻지 못했다", e)
        }
    }

    companion object {
        private const val LEASE = "plus-check"

        /** 한 번에 묻는 구독이 모두 느리게 답해도 넘지 않는다 */
        private val LEASE_DURATION: Duration = Duration.ofMinutes(10)
    }
}
