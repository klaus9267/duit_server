package duit.server.domain.friend.service

import org.springframework.stereotype.Component

/** 친구 일로 보내는 알림. 끊기, 차단, 거절은 상대에게 알리지 않는다 */
@Component
class FriendNotices {

    /** [requesterId] 가 친구가 되자고 했다 */
    fun requested(requesterId: Long, receiverId: Long) = Unit

    /** [accepterId] 가 받아 주어 친구가 됐다 */
    fun becameFriends(accepterId: Long, receiverId: Long) = Unit
}
