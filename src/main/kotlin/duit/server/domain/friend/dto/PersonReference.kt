package duit.server.domain.friend.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "앱이 화면에서 본 사람. 하나만 보낸다")
data class PersonReference(
    @field:Schema(description = "친구 번호", example = "31", nullable = true)
    val friendId: Long? = null,

    @field:Schema(description = "받은 친구 요청 번호", example = "7", nullable = true)
    val friendRequestId: Long? = null,
)
