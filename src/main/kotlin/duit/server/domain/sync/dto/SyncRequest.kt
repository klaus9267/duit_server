package duit.server.domain.sync.dto

import com.fasterxml.jackson.databind.JsonNode
import io.swagger.v3.oas.annotations.media.Schema

data class SyncRequest(
    @field:Schema(description = "지난 응답의 cursor. 처음이거나 앱이 새 종류를 다루게 되었으면 null", nullable = true)
    val cursor: String? = null,

    @field:Schema(description = "보내는 기기의 지금 시각 (epoch 밀리초). 기기 시계가 틀렸는지 본다", example = "1798300800000")
    val sentAt: Long,

    @field:Schema(description = "사람이 앱을 연 뒤 첫 요청이면 true. 기기 목록의 마지막으로 연 시각이 바뀐다")
    val opened: Boolean = false,

    @field:Schema(description = "보낼 것이 더 남아 나눠 보내는 중이면 true. 받을 것은 마지막 요청의 응답에 온다")
    val more: Boolean = false,

    @field:Schema(description = "종류별로 바뀐 것. 한 요청에 모두 합쳐 1,000건까지")
    val changes: Map<String, List<SyncChangeRequest>> = emptyMap(),
)

data class SyncChangeRequest(
    @field:Schema(description = "그 종류 안에서 가리키는 값", example = "2026-12-26")
    val key: String,

    @field:Schema(description = "사람이 바꾼 시각 (epoch 밀리초)", example = "1798300799000")
    val changedAt: Long,

    @field:Schema(description = "바꾼 값. null 이면 지운 것이다. 보내지 않은 칸은 저장된 값을 그대로 두고, null 로 보낸 칸은 비운다", nullable = true)
    val value: JsonNode?,
)
