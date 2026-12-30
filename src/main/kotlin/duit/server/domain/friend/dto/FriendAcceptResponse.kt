package duit.server.domain.friend.dto

import io.swagger.v3.oas.annotations.media.Schema

data class FriendAcceptResponse(
    @field:Schema(description = "친구 번호. 상대가 확인해야 하면 null 이고, 확인하면 알림이 온다", example = "31", nullable = true)
    val friendId: Long?,
)
