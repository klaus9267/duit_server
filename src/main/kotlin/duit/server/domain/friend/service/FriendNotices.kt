package duit.server.domain.friend.service

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.friend.repository.FriendshipRepository
import duit.server.domain.profile.service.PublicProfileService
import org.springframework.stereotype.Component

/** 친구 일로 보내는 알림. 끊기, 차단, 거절은 상대에게 알리지 않는다 */
@Component
class FriendNotices(
    private val messageAlarmService: MessageAlarmService,
    private val publicProfileService: PublicProfileService,
    private val friendshipRepository: FriendshipRepository,
) {

    /** [requesterId] 가 친구가 되자고 했다 */
    fun requested(requesterId: Long, receiverId: Long) = messageAlarmService.send(
        listOf(
            AlarmMessage(
                userId = receiverId,
                type = AlarmType.FRIEND_REQUEST,
                title = "${publicProfileService.nameOf(requesterId)}님이 친구가 되고 싶어 해요",
                body = "받으면 같이 쉬는 날을 볼 수 있어요",
                link = "/friends/requests",
            )
        )
    )

    /** [accepterId] 가 받아 주어 친구가 됐다 */
    fun becameFriends(accepterId: Long, receiverId: Long) = messageAlarmService.send(
        listOf(
            AlarmMessage(
                userId = receiverId,
                type = AlarmType.FRIEND_ADDED,
                title = "${publicProfileService.nameOf(accepterId)}님과 친구가 됐어요",
                body = "같이 쉬는 날을 찾아보세요",
                link = "/friends/${friendshipRepository.findFriendId(receiverId, accepterId)}",
            )
        )
    )
}
