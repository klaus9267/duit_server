package duit.server.application.scheduler

import duit.server.domain.location.service.LocationUsageService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 보존 기간(6개월)이 지난 위치정보 이용사실 확인자료를 매일 지운다 */
@Component
@EnableScheduling
@Profile("prod")
class LocationUsageRetentionScheduler(private val locationUsageService: LocationUsageService) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 30 4 * * *")
    fun deleteExpired() {
        try {
            val deleted = locationUsageService.deleteExpired()
            if (deleted > 0) logger.info("보존 기간이 지난 위치정보 이용사실 확인자료 {}건 삭제", deleted)
        } catch (e: Exception) {
            logger.error("위치정보 이용사실 확인자료 삭제 실패", e)
        }
    }
}
