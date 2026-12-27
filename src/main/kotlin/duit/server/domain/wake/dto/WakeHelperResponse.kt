package duit.server.domain.wake.dto

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "깨워 달라고 부탁할 사람. 친구나 같은 병동 사람 가운데 하나만 적는다")
data class WakeHelperRequest(
    @field:Schema(description = "친구 번호", example = "31", nullable = true)
    val friendId: Long? = null,

    @field:Schema(description = "같은 병동 사람의 번호", example = "12", nullable = true)
    val wardMemberId: Long? = null,
)

data class MyWakeHelperResponse(
    @field:Schema(description = "깨워 달라고 부탁해 둔 사람. 없거나, 깨워 주기로 한 사람에게 이제 알릴 수 없으면 null", nullable = true)
    val helper: WakeHelperResponse?,
)

data class WakeHelperResponse(
    @field:Schema(description = "친구면 친구가 정한 이름, 아니면 병동에서 보이는 이름", example = "윤수아")
    val name: String,

    @field:Schema(description = "친구 번호. 친구가 아니면 null", example = "31", nullable = true)
    val friendId: Long?,

    @field:Schema(description = "같은 병동 사람의 번호. 같은 병동이 아니면 null", example = "12", nullable = true)
    val wardMemberId: Long?,

    @field:Schema(description = "부탁이 어떻게 됐는지")
    val state: WakeHelperState,
)

@Schema(description = "WAITING = 답을 기다리는 중 (거절해도 이렇게 보인다), ACCEPTED = 깨워 주기로 했다, UNREACHABLE = 깨워 주기로 했지만 알림을 꺼 두어 알릴 수 없다")
enum class WakeHelperState { WAITING, ACCEPTED, UNREACHABLE }

@Schema(description = "나에게 깨워 달라고 한 사람")
data class WakeRequestResponse(
    @field:Schema(description = "부탁 번호. 전화할 번호는 이 번호에 붙여 폰에만 둔다. 그만둔 뒤에 다시 부탁받으면 번호가 달라진다", example = "5")
    val id: Long,

    @field:Schema(description = "친구면 친구가 정한 이름, 아니면 병동에서 보이는 이름", example = "최유진")
    val name: String,

    @field:Schema(description = "내가 깨워 주기로 했는지. false 면 아직 답하지 않았다")
    val accepted: Boolean,

    @field:Schema(description = "그 사람이 답이 없다고 나에게 마지막으로 알린 것. 12시간이 지났거나 없으면 null", nullable = true)
    val lastAlert: WakeAlertResponse?,
)

data class WakeAlertResponse(
    @field:Schema(description = "나에게 알린 때 (epoch 밀리초)", example = "1798402200000")
    val alertedAt: Long,

    @field:Schema(description = "그 뒤에 일어났다고 답한 때 (epoch 밀리초). 아직 답이 없으면 null", nullable = true)
    val awakeAt: Long?,
)
