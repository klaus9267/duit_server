package duit.server.domain.friend.dto

import duit.server.domain.friend.entity.FriendGroup
import duit.server.domain.friend.repository.StartDateRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "친구 그룹")
data class FriendGroupResponse(
    @field:Schema(example = "4")
    val id: Long,

    @field:Schema(description = "그룹 이름", example = "입사 동기")
    val name: String,

    @field:Schema(description = "그룹에 있는 친구 번호")
    val friendIds: List<Long>,

    @field:Schema(description = "방에서 함께 친구가 된 모임인지. true 면 서로 시작일을 보여 줄 수 있고, 방을 열어 더 부를 수 있다")
    val gathering: Boolean,

    @field:Schema(description = "이 모임에 보여 주는 내 시작일. 정하지 않았으면 null", example = "2027-03-02", nullable = true)
    val startOn: LocalDate?,

    @field:Schema(description = "모임 사람들의 시작일 (이른 날부터). 아직 정하지 않은 사람은 없다")
    val startDates: List<StartDateResponse>,
) {
    companion object {
        fun from(group: FriendGroup, friendIds: List<Long>, startDates: List<StartDateRow>) = FriendGroupResponse(
            id = group.id!!,
            name = group.name,
            friendIds = friendIds,
            gathering = group.gatheringId != null,
            startOn = group.startOn,
            startDates = startDates.map { StartDateResponse(it.friendId, it.startOn) },
        )
    }
}

data class StartDateResponse(
    @field:Schema(description = "친구 번호", example = "31")
    val friendId: Long,

    @field:Schema(description = "이 친구의 시작일", example = "2027-01-04")
    val startOn: LocalDate,
)
