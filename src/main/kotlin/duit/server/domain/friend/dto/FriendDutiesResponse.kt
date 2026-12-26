package duit.server.domain.friend.dto

import duit.server.domain.duty.dto.SharedDutyResponse
import duit.server.domain.duty.dto.SharedSleepResponse
import duit.server.domain.duty.service.SharedDuties
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "친구 한 명이 보여 주는 근무")
data class FriendDutiesResponse(
    @field:Schema(description = "친구 번호", example = "31")
    val friendId: Long,

    @field:Schema(description = "근무마다 묶은 날짜. 근무표가 없는 날과 친구가 보여 주지 않는 날은 빠진다")
    val duties: List<SharedDutyResponse>,

    @field:Schema(description = "나이트를 마치고 자는 시간. 친구가 보여 주지 않으면 비어 있다")
    val sleeps: List<SharedSleepResponse>,
) {
    companion object {
        fun from(friendId: Long, shared: SharedDuties) = FriendDutiesResponse(
            friendId = friendId,
            duties = SharedDutyResponse.listOf(shared),
            sleeps = SharedSleepResponse.listOf(shared),
        )
    }
}
