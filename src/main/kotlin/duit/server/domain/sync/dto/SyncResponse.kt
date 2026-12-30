package duit.server.domain.sync.dto

import duit.server.domain.sync.entity.SyncValue
import io.swagger.v3.oas.annotations.media.Schema

data class SyncResponse(
    @field:Schema(description = "다음 요청에 그대로 보낼 값. 계정에 저장된 것이 아직 없으면 null", nullable = true)
    val cursor: String?,

    @field:Schema(description = "true 면 cursor 가 없었거나 알 수 없는 것이라 처음부터 준 것이다. cursor 를 보냈는데 true 면 폰에 있는 것을 모두 cursor 없이 다시 보낸다")
    val reset: Boolean,

    @field:Schema(description = "받을 것이 더 남았으면 true. 새 cursor 로 바로 다시 요청한다")
    val more: Boolean,

    @field:Schema(
        description = "종류별로 다른 기기나 서버가 바꾼 것. 이번에 보낸 것도 폰이 모르던 값에 합쳐 적었으면 합친 값이 온다. 앱이 모르는 종류는 무시한다"
    )
    val changes: Map<String, List<SyncChangeResponse>>,

    @field:Schema(description = "다른 기기에서도 바꾼 것을 보내서 한쪽만 남은 것")
    val conflicts: List<SyncConflictResponse>,

    @field:Schema(description = "받지 않은 것. 폰에는 그대로 두고, 앱을 다시 켰을 때 한 번 더 보낸다")
    val rejected: List<SyncRejectionResponse>,
)

data class SyncChangeResponse(
    val key: String,

    @field:Schema(description = "사람이 바꾼 시각 (epoch 밀리초). 서버만 바꾼 것이면 0")
    val changedAt: Long,

    @field:Schema(description = "바뀐 값. null 이면 지운 것이다", nullable = true)
    val value: SyncValue?,
)

data class SyncConflictResponse(
    val collection: String,
    val key: String,

    @field:Schema(description = "남은 쪽. STORED 면 남은 값이 changes 에도 들어 있다")
    val kept: SyncSide,

    @field:Schema(description = "남지 않은 쪽의 값. 되돌리려면 이 값을 다시 보낸다. null 이면 지운 것이다", nullable = true)
    val other: SyncValue?,

    @field:Schema(description = "먼저 바꾼 기기의 이름. 지워진 기기면 null", nullable = true)
    val deviceName: String?,
)

enum class SyncSide {
    /** 이번에 보낸 값 */
    SENT,

    /** 다른 기기에서 바꿔 저장되어 있던 값 */
    STORED,
}

data class SyncRejectionResponse(
    val collection: String,
    val key: String,

    @field:Schema(description = "까닭. FULL 이면 하나를 지운 뒤에 다시 보낸다")
    val code: SyncRejectionCode,

    val message: String,
)

enum class SyncRejectionCode {
    /** 값이나 키가 잘못됐거나 이 서버가 모르는 종류다 */
    INVALID,

    /** 한 사람이 둘 수 있는 개수가 다 찼다 */
    FULL,
}
