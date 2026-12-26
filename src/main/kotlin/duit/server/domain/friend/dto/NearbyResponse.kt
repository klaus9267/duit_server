package duit.server.domain.friend.dto

import duit.server.domain.duty.service.DutySpaceRole
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "친구 추가 화면에 떠오르는 사람과 방")
data class NearbyResponse(
    @field:Schema(description = "블루투스로 알릴 내 번호. 몇 분마다 바뀌므로 받을 때마다 확인해 바꿔 알린다", example = "K7QX2MZA")
    val code: String,

    val people: List<NearbyPersonResponse>,

    @field:Schema(description = "근처 사람이 열어 둔 방")
    val rooms: List<NearbyRoomResponse>,
)

data class NearbyPersonResponse(
    @field:Schema(description = "화면을 켜 둔 동안 바뀌지 않는 번호. 알리는 번호가 바뀌어도 같은 사람으로 이어 그린다", example = "52")
    val id: Long,

    @field:Schema(description = "보낸 번호 가운데 이 사람의 것. 누를 때도 이 값을 쓴다", example = "K7QX2MZA")
    val code: String,

    @field:Schema(example = "최유진")
    val name: String,

    @field:Schema(description = "근무 공간에서 고른 역할. 아직 고르지 않았으면 null", nullable = true)
    val role: DutySpaceRole?,

    @field:Schema(description = "나와 같은 병동에 있으면 그 병동의 이름. 아니면 null", example = "72병동", nullable = true)
    val wardName: String?,

    @field:Schema(description = "내가 이미 눌렀다. 상대가 누르면 친구가 된다")
    val pressedByMe: Boolean,

    @field:Schema(description = "상대가 먼저 눌렀다. 누르면 바로 친구가 된다")
    val pressedMe: Boolean,

    @field:Schema(description = "친구 번호. 이미 친구거나 방금 상대가 눌러 친구가 됐다. 아니면 null", example = "31", nullable = true)
    val friendId: Long?,
)

data class NearbyRoomResponse(
    @field:Schema(description = "들어갈 때 쓰는 값")
    val token: String,

    @field:Schema(description = "방 이름", example = "입사 동기")
    val name: String,

    @field:Schema(description = "방을 연 사람", example = "하윤지")
    val hostName: String,

    @field:Schema(description = "모인 사람 수", example = "7")
    val memberCount: Int,
)
