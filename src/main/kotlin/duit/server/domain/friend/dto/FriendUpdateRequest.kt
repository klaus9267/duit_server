package duit.server.domain.friend.dto

import duit.server.domain.friend.service.FriendConnector
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

data class FriendUpdateRequest(
    @field:NotEmpty(message = "친구를 골라 주세요")
    @field:Size(max = FriendConnector.MAX_FRIENDS, message = "한 번에 ${FriendConnector.MAX_FRIENDS}명까지 바꿀 수 있습니다")
    @field:Schema(description = "바꿀 친구들. 그룹이나 고른 여러 명에게 한 번에 적용한다. 그사이 친구가 아니게 된 번호는 건너뛴다", example = "[31, 32]")
    val friendIds: Set<Long>,

    @field:Schema(description = "즐겨찾기. 보내지 않으면 그대로 둔다", nullable = true)
    val favorite: Boolean? = null,

    @field:Schema(description = "보여 주는 것. 보내지 않은 칸은 그대로 둔다", nullable = true)
    val shares: DutySharingRequest? = null,
)

data class DutySharingRequest(
    @field:Schema(description = "근무", nullable = true)
    val duty: Boolean? = null,

    @field:Schema(description = "쉬는 날 (오프와 휴가)", nullable = true)
    val daysOff: Boolean? = null,

    @field:Schema(description = "나이트 뒤 자는 시간", nullable = true)
    val sleep: Boolean? = null,

    @field:Schema(description = "지금 상태", nullable = true)
    val status: Boolean? = null,
)
