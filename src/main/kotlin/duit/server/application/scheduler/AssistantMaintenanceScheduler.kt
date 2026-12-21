package duit.server.application.scheduler

import duit.server.domain.assistant.service.AssistantActionService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** AI 비서 정리: 만료된 일회성 버튼(위젯·확인 버튼)을 매일 지운다 */
@Component
@EnableScheduling
@Profile("prod")
class AssistantMaintenanceScheduler(private val actionService: AssistantActionService) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 47 4 * * *", zone = "Asia/Seoul")
    fun deleteExpiredActions() {
        try {
            val deleted = actionService.deleteExpired()
            if (deleted > 0) logger.info("만료된 AI 비서 버튼 {}건 삭제", deleted)
        } catch (e: Exception) {
            logger.error("만료된 AI 비서 버튼 삭제 실패", e)
        }
    }
}
