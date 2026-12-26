package duit.server.domain.meetup.service

import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupAnswer
import org.springframework.stereotype.Component

/** 약속으로 보내는 알림 */
@Component
class MeetupNotices {

    /** 볼지 물어보거나, 약속을 적었다고 알린다 */
    fun invited(meetup: Meetup, guestUserIds: Collection<Long>) = Unit

    fun cancelled(meetup: Meetup, guestUserIds: Collection<Long>) = Unit

    /** [guestUserId] 가 답했다 */
    fun answered(meetup: Meetup, guestUserId: Long, answer: MeetupAnswer) = Unit
}
