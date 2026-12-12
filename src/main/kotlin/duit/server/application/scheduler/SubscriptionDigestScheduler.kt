package duit.server.application.scheduler

import duit.server.domain.subscription.service.SubscriptionDigestService
import duit.server.domain.subscription.service.push.PushQuietHours
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDate

/**
 * 조용한 시간(21:00 ~ 08:00)에 쌓인 구독 알람을 아침에 묶어 보낸다.
 * 08:00 직전에 시작해 아직 커밋 중인 알람까지 담기 위해 1분 늦게 돈다.
 */
@Component
@EnableScheduling
@Profile("prod")
class SubscriptionDigestScheduler(
    private val digestService: SubscriptionDigestService,
    private val quietHours: PushQuietHours,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 1 8 * * *", zone = "Asia/Seoul")
    fun sendOvernightDigest() {
        if (!quietHours.enabled) return
        val (from, to) = quietHours.overnightWindow(LocalDate.now())
        try {
            val pushes = digestService.sendDigest(from, to)
            log.info("밤사이 구독 알림 묶음 발송 - 대상 사용자: {}명 ({} ~ {})", pushes.size, from, to)
        } catch (e: Exception) {
            log.error("밤사이 구독 알림 묶음 발송 실패 ({} ~ {})", from, to, e)
        }
    }
}
