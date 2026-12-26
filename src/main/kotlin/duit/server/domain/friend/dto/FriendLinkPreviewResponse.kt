package duit.server.domain.friend.dto

import duit.server.domain.duty.dto.SharedDutyResponse
import duit.server.domain.friend.entity.FriendLinkKind
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "친구 링크를 연 사람에게 보이는 것")
data class FriendLinkPreviewResponse(
    @field:Schema(description = "링크를 만든 사람의 이름", example = "강채린")
    val ownerName: String,

    val kind: FriendLinkKind,

    @field:Schema(description = "true 면 친구 하기를 누르는 순간 친구가 되고, false 면 상대가 확인한다")
    val instant: Boolean,

    @field:Schema(description = "로그인한 사람이 만든 링크인지")
    val mine: Boolean,

    @field:Schema(description = "오늘부터 7일의 근무와 쉬는 날. QR 과 쉬는 날 링크면 비어 있다")
    val duties: List<SharedDutyResponse>,
)
