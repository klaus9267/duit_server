package duit.server.domain.meetup.dto

import duit.server.domain.meetup.entity.Meetup
import duit.server.domain.meetup.entity.MeetupAnswer
import duit.server.domain.meetup.repository.MeetupGuestRow
import duit.server.domain.meetup.repository.MeetupInvitationRow
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "오늘부터의 약속 (날짜순)")
data class MeetupsResponse(
    @field:Schema(description = "내가 물어봤거나 적은 약속")
    val hosting: List<MeetupResponse>,

    @field:Schema(description = "친구가 나에게 물어봤거나 적은 약속")
    val invited: List<MeetupInvitationResponse>,
)

@Schema(description = "내가 친구들에게 보낸 약속")
data class MeetupResponse(
    val date: LocalDate,

    @field:Schema(description = "false 면 볼지 물어본 것, true 면 만나기로 적은 것")
    val settled: Boolean,

    @field:Schema(description = "이 시각부터 빈다 (0시부터 센 분). 아침부터 비면 null", example = "840", nullable = true)
    val freeFromMinute: Int?,

    @field:Schema(description = "이 시각 전까지 빈다. 밤까지 비면 null", example = "1080", nullable = true)
    val freeUntilMinute: Int?,

    @field:Schema(description = "부른 친구들. 친구를 끊은 사람은 빠진다")
    val guests: List<MeetupGuestResponse>,
) {
    companion object {
        fun from(meetup: Meetup, guests: List<MeetupGuestRow>) = MeetupResponse(
            date = meetup.meetOn,
            settled = meetup.plan.settled,
            freeFromMinute = meetup.plan.freeFromMinute,
            freeUntilMinute = meetup.plan.freeUntilMinute,
            guests = guests.map { MeetupGuestResponse(it.friendId, it.name, it.answer) },
        )
    }
}

data class MeetupGuestResponse(
    @field:Schema(description = "친구 번호", example = "31")
    val friendId: Long,

    @field:Schema(example = "정수아")
    val name: String,

    @field:Schema(description = "아직 답하지 않았으면 null", nullable = true)
    val answer: MeetupAnswer?,
)

@Schema(description = "친구가 나에게 보낸 약속. 다른 누구를 불렀는지는 알려 주지 않는다")
data class MeetupInvitationResponse(
    @field:Schema(description = "답할 때 쓰는 번호", example = "72")
    val id: Long,

    val date: LocalDate,

    @field:Schema(description = "false 면 볼지 물어본 것, true 면 만나기로 적은 것")
    val settled: Boolean,

    @field:Schema(description = "친구가 이 시각부터 빈다 (0시부터 센 분). 아침부터 비면 null", example = "840", nullable = true)
    val freeFromMinute: Int?,

    @field:Schema(description = "친구가 이 시각 전까지 빈다. 밤까지 비면 null", example = "1080", nullable = true)
    val freeUntilMinute: Int?,

    @field:Schema(description = "보낸 친구 번호", example = "31")
    val friendId: Long,

    @field:Schema(description = "보낸 친구의 이름", example = "강채린")
    val name: String,

    @field:Schema(description = "내 답. 아직 답하지 않았으면 null", nullable = true)
    val answer: MeetupAnswer?,
) {
    companion object {
        fun from(row: MeetupInvitationRow) = MeetupInvitationResponse(
            id = row.id,
            date = row.meetOn,
            settled = row.plan.settled,
            freeFromMinute = row.plan.freeFromMinute,
            freeUntilMinute = row.plan.freeUntilMinute,
            friendId = row.hostFriendId,
            name = row.hostName,
            answer = row.answer,
        )
    }
}
