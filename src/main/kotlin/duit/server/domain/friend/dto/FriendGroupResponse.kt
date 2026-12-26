package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendGroup
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "친구 그룹")
data class FriendGroupResponse(
    @field:Schema(example = "4")
    val id: Long,

    @field:Schema(description = "그룹 이름", example = "입사 동기")
    val name: String,

    @field:Schema(description = "그룹에 있는 친구 번호")
    val friendIds: List<Long>,
) {
    companion object {
        fun from(group: FriendGroup, friendIds: List<Long>) = FriendGroupResponse(group.id!!, group.name, friendIds)
    }
}
