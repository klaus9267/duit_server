package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendRoom
import duit.server.domain.friend.entity.FriendRoomStatus
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "들어가 있는 방")
data class FriendRoomResponse(
    @field:Schema(example = "9")
    val id: Long,

    @field:Schema(description = "방 이름", example = "입사 동기")
    val name: String,

    @field:Schema(description = "OPEN = 모이는 중, COMPLETED = 모두 친구가 됐다, CLOSED = 연 사람이 닫았거나 시간이 지났다")
    val status: FriendRoomStatus,

    @field:Schema(description = "불러 주는 번호", example = "4827")
    val code: String,

    @field:Schema(description = "QR 로 그릴 주소", example = "https://www.dutyit.net/r/3q2-7wAbCdEfGhIjKlMnOp")
    val url: String,

    @field:Schema(description = "이때까지 열려 있다")
    val expiresAt: LocalDateTime,

    @field:Schema(description = "내가 연 방인지")
    val hosting: Boolean,

    @field:Schema(description = "방에 있는 사람 (들어온 순서, 연 사람이 처음)")
    val members: List<FriendRoomMemberResponse>,

    @field:Schema(description = "모두 친구가 된 뒤 나에게 생긴 그룹. 그 전에는 null", example = "4", nullable = true)
    val groupId: Long?,
) {
    companion object {
        fun from(
            room: FriendRoom,
            status: FriendRoomStatus,
            url: String,
            hosting: Boolean,
            members: List<FriendRoomMemberResponse>,
            groupId: Long?,
        ) = FriendRoomResponse(room.id!!, room.name, status, room.code, url, room.expiresAt, hosting, members, groupId)
    }
}

data class FriendRoomMemberResponse(
    @field:Schema(description = "이 방에서만 쓰는 사람 번호. 내보내거나 친구 되기를 누를 때 쓴다", example = "101")
    val id: Long,

    @field:Schema(example = "하윤지")
    val name: String,

    @field:Schema(description = "방을 연 사람인지")
    val host: Boolean,

    @field:Schema(description = "나인지")
    val me: Boolean,
)

@Schema(description = "들어가기 전에 보이는 방")
data class FriendRoomPreviewResponse(
    @field:Schema(description = "들어갈 때 쓰는 값")
    val token: String,

    @field:Schema(description = "방 이름", example = "입사 동기")
    val name: String,

    @field:Schema(description = "방을 연 사람", example = "하윤지")
    val hostName: String,

    @field:Schema(description = "먼저 들어온 세 사람의 이름 (연 사람 포함)")
    val memberNames: List<String>,

    @field:Schema(description = "모인 사람 수 (연 사람 포함)", example = "7")
    val memberCount: Int,

    @field:Schema(description = "이미 들어가 있는 방인지")
    val joined: Boolean,

    @field:Schema(description = "이때까지 열려 있다")
    val expiresAt: LocalDateTime,
) {
    companion object {
        fun from(room: FriendRoom, hostName: String, memberNames: List<String>, memberCount: Int, joined: Boolean) =
            FriendRoomPreviewResponse(room.token, room.name, hostName, memberNames, memberCount, joined, room.expiresAt)
    }
}
