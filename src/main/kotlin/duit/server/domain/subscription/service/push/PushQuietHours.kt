package duit.server.domain.subscription.service.push

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 구독 푸시를 보내지 않는 시간 (21:00 ~ 다음 날 08:00, 서버 기본 시간대 Asia/Seoul).
 * 채용공고는 3시간마다(0·3·6시 포함) 수집되므로, 이 시간에 만든 알람은 앱 알림함에만 쌓고 푸시는 미뤄 두었다가
 * ([duit.server.domain.alarm.entity.Alarm.pushPending]) 아침에 한 번에 보낸다
 * ([duit.server.application.scheduler.SubscriptionDigestScheduler]).
 * 북마크 알림도 같은 이유로 밤 시간대 일정을 전날 20시로 당겨 보낸다 (EventAlarmScheduler).
 *
 * 테스트는 실행 시각과 무관하게 바로 보내도록 `push.quiet-hours.enabled=false` 로 끈다.
 */
@Component
class PushQuietHours(
    @Value("\${push.quiet-hours.enabled:true}") val enabled: Boolean,
    /** 테스트에서 시각을 고정할 때만 준다. 없으면 부를 때마다 서버 기본 시간대(기동 중 TimeZoneConfig 가 정한다)로 읽는다 */
    private val clock: Clock? = null,
) {
    fun isQuiet(at: LocalDateTime): Boolean {
        if (!enabled) return false
        val time = at.toLocalTime()
        return time >= START || time < END
    }

    fun isQuietNow(): Boolean = isQuiet(clock?.let(LocalDateTime::now) ?: LocalDateTime.now())

    companion object {
        val START: LocalTime = LocalTime.of(21, 0)
        val END: LocalTime = LocalTime.of(8, 0)
    }
}
