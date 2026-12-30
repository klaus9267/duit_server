package duit.server.domain.alarm.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.entity.V2_VOLUNTEER_INBOX_ALARM_TYPES
import duit.server.domain.common.extensions.ellipsize
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration

/** 행사·공고·봉사를 가리키지 않고 글로만 알리는 알람 한 건 */
data class AlarmMessage(
    val userId: Long,
    val type: AlarmType,
    val title: String,
    val body: String,
    /** 눌렀을 때 앱에서 열 곳. 알림함과 푸시에 함께 남는다 */
    val link: String,
    /** 푸시에만 더 싣는 값. 알림함에는 남지 않고 아침으로 미룬 푸시에도 없으므로, 화면을 여는 데 꼭 필요한 값은 [link] 에 담는다 */
    val data: Map<String, String> = emptyMap(),
    /** 바로 보낼 때 푸시에 거는 것 ([SubscriptionPush.completedByApp], [SubscriptionPush.timeSensitiveFor]) */
    val completedByApp: Boolean = false,
    val timeSensitiveFor: Duration? = null,
)

/**
 * 글 알람을 알림함에 넣고, 커밋 뒤 푸시한다.
 *
 * - 푸시를 끈 사용자에게는 알림함에만 넣는다. 그 사이 탈퇴한 사용자에게는 만들지 않는다.
 * - 조용한 시간이면 아침 묶음으로 미룬다. 지금 알아야 뜻이 있는 것만 urgent 로 바로 보낸다.
 * - 한 번에 같은 사람에게 여러 건이면 푸시는 한 건으로 묶는다. urgent 는 저마다 바로 봐야 하므로 묶지 않는다.
 * - 종류는 앱이 모를 수 있으므로 알림함에는 글을 그대로 보여 준다 ([duit.server.domain.alarm.entity.Alarm.title]).
 *   이미 배포된 앱이 받는 종류는 가리키는 대상이 꼭 있어야 해서 여기서 쓰지 않는다.
 */
@Service
class MessageAlarmService(
    private val userRepository: UserRepository,
    private val alarmDelivery: AlarmDelivery,
) {

    @Transactional(propagation = Propagation.MANDATORY)
    fun send(messages: List<AlarmMessage>, urgent: Boolean = false) {
        if (messages.isEmpty()) return
        messages.forEach { require(it.type !in V2_VOLUNTEER_INBOX_ALARM_TYPES) { "대상이 있어야 하는 알람 종류입니다: ${it.type}" } }

        val pushByUser = messages.map(AlarmMessage::userId).distinct()
            .chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(userRepository::findPushSettings)
            .associate { it.userId to (it.push == true) }
        val messagesByAlarm = messages.filter { it.userId in pushByUser }.associateBy(::alarmOf)

        alarmDelivery.deliver(
            alarms = messagesByAlarm.keys.toList(),
            urgent = urgent,
            allowsPush = { pushByUser.getValue(it.user.id!!) },
        ) { userId, alarms ->
            if (urgent || alarms.size == 1) alarms.map { pushOf(it, messagesByAlarm.getValue(it)) }
            else listOf(SubscriptionPushComposer.digest(userId, alarms, overnight = false))
        }
    }

    private fun alarmOf(message: AlarmMessage) = Alarm(
        user = userRepository.getReferenceById(message.userId),
        type = message.type,
        title = message.title.ellipsize(Alarm.TITLE_LENGTH),
        body = message.body.ellipsize(Alarm.BODY_LENGTH),
        link = message.link.also { require(it.length <= Alarm.LINK_LENGTH) { "알람 링크가 너무 깁니다 (${it.length}자)" } },
    )

    /** 받은 값이 type·link·alarmId 를 덮지 못하게 뒤에 붙인다 */
    private fun pushOf(alarm: Alarm, message: AlarmMessage): SubscriptionPush =
        SubscriptionPushComposer.single(alarm).let {
            it.copy(
                data = message.data + it.data,
                completedByApp = message.completedByApp,
                timeSensitiveFor = message.timeSensitiveFor,
            )
        }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
    }
}
