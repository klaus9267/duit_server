package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendGroup
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

data class FriendRoomRequest(
    @field:NotBlank(message = "방 이름을 적어 주세요")
    @field:Size(max = FriendGroup.NAME_LENGTH, message = "방 이름이 너무 깁니다")
    @field:Schema(description = "방 이름. 모두 친구가 되면 저마다 이 이름의 그룹이 생긴다", example = "입사 동기")
    val name: String,

    @field:Schema(description = "이미 있는 모임에 더 부를 때 그 그룹 번호. 새로 들어온 사람은 이 그룹과 이어진다", example = "4", nullable = true)
    val groupId: Long? = null,
)

data class FriendRoomCodeRequest(
    @field:Pattern(regexp = "\\d{4}", message = "방 번호는 숫자 네 자리입니다")
    @field:Schema(description = "불러 준 네 자리 번호", example = "4827")
    val code: String,
)

data class FriendRoomCompleteRequest(
    @field:NotEmpty(message = "친구가 될 사람이 없습니다")
    @field:Schema(description = "화면에 보인 사람 번호 전부 (members 의 id)", example = "[101, 102, 103]")
    val memberIds: Set<Long>,
)
