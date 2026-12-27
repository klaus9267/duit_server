package duit.server.domain.wake.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.domain.ward.service.WardNames
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/**
 * 알람을 챙기는 일로 보내는 알림. 거절한 것과 부탁을 거둔 것은 상대에게 알리지 않는다.
 *
 * 상대의 이름은 받는 사람이 아는 이름으로 적는다. 알림함에 오래 남으므로 친구가 아닌 병동 사람은 이름을 가린다.
 * 그사이 모르는 사이가 됐거나 어느 쪽이 차단했으면 보내지 않는다. 근무나 어디에 있는지는 적지 않는다
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class WakeNotices(
    private val messageAlarmService: MessageAlarmService,
    private val wakePeople: WakePeople,
) {

    /** [userId] 가 [helperId] 에게 깨워 달라고 부탁했다 */
    fun asked(userId: Long, helperId: Long, now: LocalDateTime) = send(receiverId = helperId, aboutId = userId, urgent = now.hour in ASKING_HOURS) { name ->
        AlarmMessage(
            userId = helperId,
            type = AlarmType.WAKE_HELP_REQUEST,
            title = "${name}님이 깨워 달라고 해요",
            body = "알람에 ${NO_ANSWER_MINUTES}분 동안 답이 없으면 알려 드려요",
            link = REQUESTS_LINK,
        )
    }

    /** [helperId] 가 깨워 주기로 했다 */
    fun accepted(userId: Long, helperId: Long, now: LocalDateTime) = send(receiverId = userId, aboutId = helperId, urgent = now.hour in ASKING_HOURS) { name ->
        AlarmMessage(
            userId = userId,
            type = AlarmType.WAKE_HELP_ACCEPTED,
            title = "${name}님이 깨워 주기로 했어요",
            body = "알람에 ${NO_ANSWER_MINUTES}분 동안 답이 없으면 ${name}님에게 알려요",
            link = HELPER_LINK,
        )
    }

    /** 깨워 주기로 했던 [helperId] 가 그만뒀다. 내일도 깨워 줄 줄 알고 자면 안 되므로 밤에도 바로 알린다 */
    fun ended(userId: Long, helperId: Long) = send(receiverId = userId, aboutId = helperId) { name ->
        AlarmMessage(
            userId = userId,
            type = AlarmType.WAKE_HELP_ENDED,
            title = "${name}님이 이제 깨워 주기 어려워요",
            body = "다른 사람에게 부탁해 주세요",
            link = HELPER_LINK,
        )
    }

    /** 깨워 주기로 한 사람에게 이제 알릴 수 없다. 친구를 끊었는지 차단했는지 탈퇴했는지는 드러내지 않으므로, 누구인지도 적지 않는다 */
    fun lost(userId: Long) = messageAlarmService.send(
        listOf(
            AlarmMessage(
                userId = userId,
                type = AlarmType.WAKE_HELP_ENDED,
                title = "이제 깨워 줄 사람이 없어요",
                body = "깨워 주기로 한 분에게 더는 알릴 수 없어요. 다른 사람에게 부탁해 주세요",
                link = HELPER_LINK,
            )
        ),
        urgent = true,
    )

    /**
     * [userId] 가 [alarm] 에 답이 없다. 전화할 번호는 [helperId] 의 폰에만 있어서, 폰이 부탁 번호로 찾아 전화 버튼을 붙인다
     * @return 보냈는지. 그사이 모르는 사이가 됐으면 보내지 않는다
     */
    fun noAnswer(userId: Long, helperId: Long, requestId: Long, alarm: WakeAlarm) = send(receiverId = helperId, aboutId = userId) { name ->
        AlarmMessage(
            userId = helperId,
            type = AlarmType.WAKE_NO_ANSWER,
            title = "${name}님이 아직 답이 없어요",
            body = "알람 시각에서 ${NO_ANSWER_MINUTES}분이 지났어요. 전화로 한 번 깨워 주세요",
            link = REQUESTS_LINK,
            data = mapOf("requestId" to requestId.toString(), "ringsAt" to alarm.ringsAt.toEpochMillis().toString()),
            completedByApp = true,
            timeSensitiveFor = Duration.ofHours(1),
        )
    }

    /** 답이 없다고 [helperId] 에게 알린 [userId] 가 일어났다 */
    fun answered(userId: Long, helperId: Long) = send(receiverId = helperId, aboutId = userId) { name ->
        AlarmMessage(
            userId = helperId,
            type = AlarmType.WAKE_ANSWERED,
            title = "${name}님이 일어났어요",
            body = "이제 전화하지 않아도 돼요",
            link = REQUESTS_LINK,
            timeSensitiveFor = Duration.ofHours(1),
        )
    }

    /** 바뀐 근무나 알람 설정을 폰이 아직 받지 못했다 */
    fun unconfirmed(userId: Long) = messageAlarmService.send(
        listOf(
            AlarmMessage(
                userId = userId,
                type = AlarmType.WAKE_ALARM_UNCONFIRMED,
                title = "내일 알람을 확인하지 못했어요",
                body = "폰에서 듀잇을 한 번 열어 주세요",
                link = "/wake/alarms",
            )
        ),
        urgent = true,
    )

    private fun send(receiverId: Long, aboutId: Long, urgent: Boolean = true, message: (name: String) -> AlarmMessage): Boolean {
        val person = wakePeople.findClose(receiverId, listOf(aboutId))[aboutId] ?: return false
        val name = if (person.friendId == null) WardNames.mask(person.name) else person.name
        messageAlarmService.send(listOf(message(name)), urgent)
        return true
    }

    companion object {
        private const val REQUESTS_LINK = "/wake/requests"
        private const val HELPER_LINK = "/wake/helper"
        private val NO_ANSWER_MINUTES = WakeWatcher.NO_ANSWER_AFTER.toMinutes()

        /** 부탁은 내일 새벽을 앞둔 밤에 오간다. 21시에 조용한 시간이 시작돼도 23시까지는 바로 보낸다 */
        private val ASKING_HOURS = 8 until 23
    }
}
