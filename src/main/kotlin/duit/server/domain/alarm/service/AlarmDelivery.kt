package duit.server.domain.alarm.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * 만들거나 다시 올린 알람을 저장하고 푸시한다. 알람은 호출한 트랜잭션과 함께 커밋하고, 푸시는 커밋 뒤에 나간다.
 * 조용한 시간([PushQuietHours])에는 알림함에만 두고 [Alarm.pushPending] 으로 미룬다. 아침에 사용자당 한 건으로 묶어 보낸다
 * ([duit.server.domain.subscription.service.SubscriptionDigestService]).
 */
@Component
class AlarmDelivery(
    private val alarmRepository: AlarmRepository,
    private val pushSender: SubscriptionPushSender,
    private val quietHours: PushQuietHours,
) {

    /**
     * @param urgent 조용한 시간에도 바로 보낸다
     * @param allowsPush 받는 사람이 푸시를 켰는지. 끈 사람의 알람은 알림함에만 둔다
     * @param compose 한 사람의 알람들로 푸시를 만든다. 기본은 한 건이고, 알람이 여럿이면 [alarms] 에서 앞선 것을 대표로 묶는다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun deliver(
        alarms: List<Alarm>,
        urgent: Boolean = false,
        allowsPush: (Alarm) -> Boolean = { it.user.allowsPush() },
        compose: (userId: Long, alarms: List<Alarm>) -> List<SubscriptionPush> = { userId, userAlarms ->
            listOf(SubscriptionPushComposer.forUser(userId, userAlarms))
        },
    ) {
        if (alarms.isEmpty()) return
        val pushable = alarms.filter(allowsPush)
        val postponed = !urgent && quietHours.isQuietNow()
        if (postponed) pushable.forEach { it.pushPending = true }
        alarmRepository.saveAll(alarms)
        if (postponed) return
        pushSender.sendAfterCommit(
            pushable.groupBy { it.user.id!! }.flatMap { (userId, userAlarms) -> compose(userId, userAlarms) }
        )
    }
}
