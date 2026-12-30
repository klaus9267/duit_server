package duit.server.domain.meetup.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.common.extensions.toKoreanText
import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupAnswer
import duit.server.domain.meetup.entity.MeetupPlan
import duit.server.domain.profile.service.PublicProfileService
import org.springframework.stereotype.Component
import java.time.LocalTime

/** 약속으로 보내는 알림. 누르면 그날을 연다 */
@Component
class MeetupNotices(
    private val messageAlarmService: MessageAlarmService,
    private val publicProfileService: PublicProfileService,
) {

    /** 볼지 물어보거나, 약속을 적었다고 알린다 */
    fun invited(meetup: Meetup, guestUserIds: Collection<Long>) {
        if (guestUserIds.isEmpty()) return
        val host = hostName(meetup)
        val date = meetup.meetOn.toKoreanText()
        if (meetup.plan.settled) send(meetup, guestUserIds, AlarmType.MEETUP_SETTLED, "${host}님과 약속이 생겼어요", "${date}에 만나요")
        else send(meetup, guestUserIds, AlarmType.MEETUP_INVITED, "${host}님이 물어봤어요", "${date}에 볼래? 나는 ${meetup.plan.freeText()} 비어.")
    }

    fun cancelled(meetup: Meetup, guestUserIds: Collection<Long>) {
        if (guestUserIds.isEmpty()) return
        send(
            meetup, guestUserIds, AlarmType.MEETUP_CANCELLED,
            title = "${meetup.meetOn.toKoreanText()} 약속이 취소됐어요",
            body = "${hostName(meetup)}님이 취소했어요",
        )
    }

    /** [guestUserId] 가 답했다 */
    fun answered(meetup: Meetup, guestUserId: Long, answer: MeetupAnswer) {
        val guest = publicProfileService.nameOf(guestUserId)
        val date = meetup.meetOn.toKoreanText()
        val (title, body) = when (answer) {
            MeetupAnswer.YES -> "${guest}님이 좋대요" to "${date}에 볼 수 있어요"
            MeetupAnswer.NO -> "${guest}님은 어렵대요" to "${date}에는 볼 수 없어요"
        }
        send(meetup, listOf(meetup.user.id!!), AlarmType.MEETUP_ANSWERED, title, body)
    }

    private fun send(meetup: Meetup, userIds: Collection<Long>, type: AlarmType, title: String, body: String) =
        messageAlarmService.send(userIds.map { AlarmMessage(it, type, title, body, link = "/meetups/${meetup.meetOn}") })

    private fun hostName(meetup: Meetup): String = publicProfileService.nameOf(meetup.user.id!!)

    private fun MeetupPlan.freeText(): String {
        val from = freeFromMinute?.let(::clockText)
        val until = freeUntilMinute?.let(::clockText)
        return when {
            from == null && until == null -> "하루 종일"
            until == null -> "${from}부터"
            from == null -> "$until 전까지"
            else -> "${from}부터 ${until}까지"
        }
    }

    private fun clockText(minute: Int): String = LocalTime.of(minute / 60, minute % 60).toKoreanText()
}
