package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendLinkKind
import io.swagger.v3.oas.annotations.media.Schema

data class FriendLinkRequest(
    @field:Schema(
        description = "QR = 화면에 띄우는 QR (10분 안에 찍으면 바로 친구, 하루 안이면 내가 확인), " +
            "ONE = 한 사람에게 보내는 링크 (7일, 한 사람이 친구가 되면 닫힌다), " +
            "MANY = 여러 명에게 보내는 링크 (7일, 누른 사람을 내가 한 명씩 확인한다), " +
            "DAYS_OFF_ONE = 한 사람에게 보내는 쉬는 날 (7일, 처음 연 브라우저에서만 열린다), " +
            "DAYS_OFF_MANY = 여러 명에게 보내는 쉬는 날 (7일)",
    )
    val kind: FriendLinkKind,
)
