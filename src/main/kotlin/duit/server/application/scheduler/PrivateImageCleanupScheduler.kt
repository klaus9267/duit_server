package duit.server.application.scheduler

import duit.server.domain.image.service.PrivateImageService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 바꾸거나 지워서 더 쓰지 않는 그림을 매일 지운다 */
@Component
@EnableScheduling
@Profile("prod")
class PrivateImageCleanupScheduler(private val privateImageService: PrivateImageService) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 52 4 * * *", zone = "Asia/Seoul")
    fun deleteUnused() {
        try {
            val deleted = privateImageService.deleteUnused()
            if (deleted > 0) logger.info("쓰지 않는 그림 {}장 삭제", deleted)
        } catch (e: Exception) {
            logger.error("쓰지 않는 그림 삭제 실패", e)
        }
    }
}
