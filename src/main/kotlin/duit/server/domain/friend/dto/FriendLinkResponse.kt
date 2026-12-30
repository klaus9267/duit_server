package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendLink
import duit.server.domain.friend.entity.FriendLinkKind
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "내가 만든 친구 링크")
data class FriendLinkResponse(
    @field:Schema(example = "12")
    val id: Long,

    val kind: FriendLinkKind,

    @field:Schema(description = "보내거나 QR 로 그릴 주소", example = "https://www.dutyit.net/f/3q2-7wAbCdEfGhIjKlMnOp")
    val url: String,

    @field:Schema(description = "이때까지 누르면 바로 친구가 된다. 지나면 내가 확인한다. QR 화면은 이 시각 전에 새로 받는다")
    val instantUntil: LocalDateTime,

    @field:Schema(description = "이때까지 열린다")
    val expiresAt: LocalDateTime,
) {
    companion object {
        fun from(link: FriendLink, url: String) = FriendLinkResponse(
            id = link.id!!,
            kind = link.kind,
            url = url,
            instantUntil = link.instantUntil,
            expiresAt = link.expiresAt,
        )
    }
}
