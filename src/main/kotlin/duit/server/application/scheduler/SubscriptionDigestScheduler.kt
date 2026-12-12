package duit.server.application.scheduler

import duit.server.domain.subscription.service.SubscriptionDigestService
import duit.server.domain.subscription.service.push.PushQuietHours
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * 조용한 시간(21:00 ~ 08:00)에 미뤄 둔 구독 푸시를 아침에 보낸다.
 *
 * 08:01 에 밤사이 알람을 보내고, 저녁까지 10분마다 다시 확인한다. 08:01 에 서버가 내려가 있었거나,
 * 08:00 직전에 시작한 수집이 그 뒤에 커밋한 알람도 그렇게 늦지 않게 나간다. 보낸 알람은 표시가 지워져 다시 보내지 않는다.
 */
@Component
@EnableScheduling
@Profile("prod")
class SubscriptionDigestScheduler(
    private val digestService: SubscriptionDigestService,
    private val quietHours: PushQuietHours,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(cron = "0 1/10 8-20 * * *", zone = "Asia/Seoul")
    fun sendPendingPushes() {
        if (quietHours.isQuietNow()) return
        try {
            val pushes = digestService.sendPending(LocalDateTime.now())
            if (pushes.isNotEmpty()) log.info("미뤄 둔 구독 푸시 발송 - 대상 사용자: {}명", pushes.size)
        } catch (e: Exception) {
            log.error("미뤄 둔 구독 푸시 발송 실패 - 다음 실행에서 다시 보낸다", e)
        }
    }
}
