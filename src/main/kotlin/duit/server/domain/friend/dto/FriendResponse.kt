package duit.server.domain.friend.dto

import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.entity.DutyStatus
import duit.server.domain.duty.service.DutySpaceRole
import duit.server.domain.friend.repository.FriendRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "내 친구")
data class FriendResponse(
    @field:Schema(description = "친구 번호. 끊었다가 다시 친구가 되면 바뀐다", example = "31")
    val id: Long,

    @field:Schema(description = "친구가 정한 이름", example = "윤수아")
    val name: String,

    @field:Schema(description = "친구가 근무 공간에서 고른 역할. 아직 고르지 않았으면 null", nullable = true)
    val role: DutySpaceRole?,

    @field:Schema(description = "즐겨찾기")
    val favorite: Boolean,

    @field:Schema(description = "내가 이 친구에게 보여 주는 것")
    val shares: DutySharingResponse,

    @field:Schema(description = "이 친구가 나에게 보여 주는 것")
    val sharesWithMe: DutySharingResponse,

    @field:Schema(description = "이날부터 서로의 근무가 보인다 (친구가 된 달의 1일)", example = "2026-12-01")
    val visibleFrom: LocalDate,

    @field:Schema(description = "지금 상태. 친구가 보여 주지 않으면 null", nullable = true)
    val status: DutyStatus?,
) {
    companion object {
        fun from(friend: FriendRow, role: DutySpaceRole?, status: DutyStatus?) = FriendResponse(
            id = friend.friendId,
            name = friend.name,
            role = role,
            favorite = friend.favorite,
            shares = DutySharingResponse.from(friend.shares),
            sharesWithMe = DutySharingResponse.from(friend.sharesWithMe),
            visibleFrom = friend.visibleFrom,
            status = status,
        )
    }
}

@Schema(description = "보여 주는 것. 개인 일정과 메모는 누구에게도 보이지 않는다")
data class DutySharingResponse(
    @field:Schema(description = "근무")
    val duty: Boolean,

    @field:Schema(description = "쉬는 날 (오프와 휴가)")
    val daysOff: Boolean,

    @field:Schema(description = "나이트 뒤 자는 시간")
    val sleep: Boolean,

    @field:Schema(description = "지금 상태 (근무 중, 자는 중 …)")
    val status: Boolean,
) {
    companion object {
        fun from(sharing: DutySharing) = DutySharingResponse(sharing.duty, sharing.daysOff, sharing.sleep, sharing.status)
    }
}
