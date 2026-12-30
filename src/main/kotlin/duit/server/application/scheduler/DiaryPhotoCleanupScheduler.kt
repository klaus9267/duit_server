package duit.server.application.scheduler

import duit.server.domain.diary.service.DiaryPhotoService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** 바꾸거나 지워서 더 쓰지 않는 일지 사진을 매일 지운다. 두 서버가 함께 돌아도 같은 사진을 한 번씩만 지운다 */
@Component
@EnableScheduling
@Profile("prod")
class DiaryPhotoCleanupScheduler(private val diaryPhotoService: DiaryPhotoService) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 57 4 * * *", zone = "Asia/Seoul")
    fun deleteUnused() {
        try {
            var total = 0
            do {
                val deleted = diaryPhotoService.deleteUnused()
                total += deleted
            } while (deleted == DiaryPhotoService.CLEANUP_BATCH)
            if (total > 0) logger.info("쓰지 않는 일지 사진 {}장 삭제", total)
        } catch (e: Exception) {
            logger.error("쓰지 않는 일지 사진 삭제 실패", e)
        }
    }
}
