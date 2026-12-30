package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.service.FriendConnector
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.LocalDate

data class FriendGroupRequest(
    @field:NotBlank(message = "그룹 이름을 적어 주세요")
    @field:Size(max = FriendGroup.NAME_LENGTH, message = "그룹 이름이 너무 깁니다")
    @field:Schema(description = "그룹 이름. 나만 본다", example = "입사 동기")
    val name: String,

    @field:Size(max = FriendConnector.MAX_FRIENDS, message = "한 그룹에 ${FriendConnector.MAX_FRIENDS}명까지 넣을 수 있습니다")
    @field:Schema(description = "그룹에 있을 친구 전부. 그사이 친구가 아니게 된 번호는 건너뛴다", example = "[31, 32]")
    val friendIds: Set<Long>,
)

data class StartDateRequest(
    @field:Schema(description = "내 시작일. 아직 모르면 null", example = "2027-03-02", nullable = true)
    val startOn: LocalDate?,
)
