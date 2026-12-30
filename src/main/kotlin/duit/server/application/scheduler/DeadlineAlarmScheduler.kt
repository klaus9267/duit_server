package duit.server.application.scheduler

import duit.server.domain.deadline.service.DeadlineAlarmService
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 마감 알림. 9·12·20시 회차를 제시각에 보내고, 그때 서버가 꺼져 있었거나 도중에 멈춘 회차는 밤이 되기 전까지 5분마다 이어서 한다.
 */
@Component
@EnableScheduling
@Profile("prod")
class DeadlineAlarmScheduler(
    private val deadlineAlarmService: DeadlineAlarmService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 */5 9-20 * * *", zone = "Asia/Seoul")
    fun sendDueSlots() {
        try {
            deadlineAlarmService.sendDueSlots()
        } catch (e: Exception) {
            log.error("마감 알림 실패 - 다음 실행에서 다시 한다", e)
        }
    }
}
