package duit.server.domain.diary.dto

import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.diary.entity.DiaryEntry
import io.swagger.v3.oas.annotations.media.Schema

data class DiarySyncResponse(
    @field:Schema(description = "다음 요청에 그대로 보낼 값", example = "mc3x1k2.43")
    val cursor: String,

    @field:Schema(
        description = "true 면 cursor 가 없었거나 알 수 없는 것이라 처음부터 준 것이다. " +
            "cursor 를 보냈는데 true 면 폰에 있는 장을 모두 처음 보내는 것처럼 다시 보낸다"
    )
    val reset: Boolean,

    @field:Schema(description = "받을 장이 더 남았으면 true. 새 cursor 로 바로 다시 요청한다")
    val more: Boolean,

    @field:Schema(description = "다른 기기에서 바뀐 장. 이번 요청에 넣은 장은 다시 주지 않는다")
    val entries: List<DiaryEntryResponse> = emptyList(),

    @field:Schema(description = "저장한 장. 지난번에 저장했는데 응답을 받지 못해 다시 보낸 장도 여기에 온다")
    val saved: List<DiarySavedResponse> = emptyList(),

    @field:Schema(description = "이 기기가 보지 못한 변경이 있어 저장하지 않은 장. 저장되어 있는 것을 준다. 폰이 두 글을 합쳐 이 version 을 baseVersion 으로 다시 보낸다")
    val conflicts: List<DiaryEntryResponse> = emptyList(),

    @field:Schema(description = "받을 수 없는 장. 폰에는 그대로 둔다")
    val rejected: List<DiaryRejectionResponse> = emptyList(),
)

data class DiaryEntryResponse(
    val id: String,

    @field:Schema(description = "이 장을 몇 번째 고친 것인지. 고쳐서 보낼 때 baseVersion 으로 쓴다", example = "4")
    val version: Int,

    @field:Schema(description = "잠근 글 (base64). 지운 장이면 null", nullable = true)
    val body: ByteArray?,

    @field:Schema(description = "붙인 사진의 해시. 없으면 null", nullable = true)
    val photoHash: String?,

    @field:Schema(description = "저장한 시각 (epoch 밀리초)", example = "1798300800000")
    val savedAt: Long,
) {
    companion object {
        fun from(entry: DiaryEntry) =
            DiaryEntryResponse(entry.entryId, entry.version, entry.body, entry.photoHash, entry.savedAt.toEpochMillis())
    }
}

data class DiarySavedResponse(
    val id: String,

    @field:Schema(description = "저장된 version", example = "4")
    val version: Int,

    @field:Schema(description = "저장한 시각 (epoch 밀리초)", example = "1798300800000")
    val savedAt: Long,
) {
    companion object {
        fun from(entry: DiaryEntry) = DiarySavedResponse(entry.entryId, entry.version, entry.savedAt.toEpochMillis())
    }
}

data class DiaryRejectionResponse(
    val id: String,
    val message: String,
)
