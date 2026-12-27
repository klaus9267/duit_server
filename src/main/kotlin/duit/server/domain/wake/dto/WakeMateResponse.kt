package duit.server.domain.wake.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

@Schema(description = "같은 날 같은 근무라 같이 일어나는 사람")
data class WakeMateResponse(
    @field:Schema(description = "친구면 친구가 정한 이름, 아니면 병동에서 보이는 이름", example = "윤수아")
    val name: String,

    @field:Schema(description = "친구 번호. 친구가 아니면 null", example = "31", nullable = true)
    val friendId: Long?,

    @field:Schema(description = "같은 병동 사람의 번호. 같은 병동이 아니면 null", example = "12", nullable = true)
    val wardMemberId: Long?,

    @field:Schema(description = "일어났는지")
    val state: WakeMateState,

    @field:Schema(description = "일어났다고 답한 때 (epoch 밀리초). 아직이면 null", nullable = true)
    val awakeAt: Long?,

    @field:Schema(description = "깨울 수 있는지. 아직 답이 없고 그 사람의 폰에 알림이 갈 때만 true")
    val canNudge: Boolean,
)

@Schema(description = "BEFORE_ALARM = 아직 알람이 울리지 않았다, NO_ANSWER = 울렸는데 아직 답이 없다, AWAKE = 일어났다")
enum class WakeMateState { BEFORE_ALARM, NO_ANSWER, AWAKE }

@Schema(description = "깨울 사람. 친구 번호와 병동 사람 번호 가운데 하나만 적는다")
data class WakeNudgeRequest(
    @field:Schema(description = "같이 일어나는 근무의 날짜", example = "2026-12-28")
    val dutyDate: LocalDate,

    @field:Schema(description = "친구 번호", example = "31", nullable = true)
    val friendId: Long? = null,

    @field:Schema(description = "같은 병동 사람의 번호", example = "12", nullable = true)
    val wardMemberId: Long? = null,
)
