package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.SUBSCRIPTION_ALARM_TYPES
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 조용한 시간에 알림함에만 쌓인 구독 알람을 아침에 사용자당 푸시 한 건으로 알린다.
 * 그 사이 앱에서 이미 읽은 알람과 푸시를 끈 사용자는 건너뛴다.
 */
@Service
class SubscriptionDigestService(
    private val alarmRepository: AlarmRepository,
    private val pushSender: SubscriptionPushSender,
) {

    /** @return 보낼 푸시 (사용자당 한 건) */
    @Transactional(readOnly = true)
    fun sendDigest(from: LocalDateTime, to: LocalDateTime): List<SubscriptionPush> {
        val pushes = alarmRepository.findUnreadCreatedBetween(SUBSCRIPTION_ALARM_TYPES, from, to)
            .filter { it.user.alarmSettings.allowsPush() }
            .groupBy { it.user.id!! }
            .map { (userId, alarms) ->
                if (alarms.size == 1) SubscriptionPushComposer.single(alarms.single())
                else SubscriptionPushComposer.digest(userId, alarms, overnight = true)
            }
        pushSender.sendAfterCommit(pushes)
        return pushes
    }
}
