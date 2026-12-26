package duit.server.domain.friend.dto

import duit.server.domain.friend.repository.FriendRequestRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "주고받은 친구 요청")
data class FriendRequestsResponse(
    @field:Schema(description = "받고 아직 답하지 않은 요청 (최근 것부터)")
    val received: List<FriendRequestResponse>,

    @field:Schema(description = "보내고 답을 기다리는 요청 (최근 것부터)")
    val sent: List<FriendRequestResponse>,
)

data class FriendRequestResponse(
    @field:Schema(example = "7")
    val id: Long,

    @field:Schema(description = "상대의 이름", example = "최유진")
    val name: String,

    @field:Schema(description = "보낸 때. 30일이 지나면 사라진다")
    val requestedAt: LocalDateTime,
) {
    companion object {
        fun from(row: FriendRequestRow) = FriendRequestResponse(row.id, row.name, row.requestedAt)
    }
}
