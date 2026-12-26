package duit.server.domain.diary.dto

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.diary.entity.DiaryContent
import io.swagger.v3.oas.annotations.media.Schema
import java.util.Base64

data class DiarySyncRequest(
    @field:Schema(description = "이 기기에서 열어 둔 일지", example = "0f8fad5b-d9cb-469f-a165-70867728950e")
    val vaultId: String,

    @field:Schema(description = "지난 응답의 cursor. 처음이면 null", example = "mc3x1k2.41", nullable = true)
    val cursor: String? = null,

    @field:Schema(description = "이 기기에서 쓰거나 지운 장. 한 요청에 100장까지")
    val changes: List<DiaryChangeRequest> = emptyList(),

    @field:Schema(description = "보낼 장이 더 남아 나눠 보내는 중이면 true. 받을 장은 마지막 요청의 응답에 온다")
    val more: Boolean = false,
)

data class DiaryChangeRequest(
    @field:Schema(description = "장의 ID", example = "Zk3vX9wq0LrB7yTn2HsD5A")
    val id: String,

    @field:Schema(description = "이 기기가 받아 본 version. 서버에서 받은 적이 없는 새 장이면 0", example = "3")
    val baseVersion: Int,

    @field:Schema(description = "잠근 글 (base64). 푼 크기 64KB까지. null 이면 지운다", type = "string", format = "byte", nullable = true)
    val body: JsonNode?,

    @field:Schema(description = "붙인 사진의 해시. 먼저 올려 둔다. 사진이 없으면 null", type = "string", nullable = true)
    val photoHash: JsonNode?,
) {
    /** @throws IllegalArgumentException 받을 수 없는 내용이다. 메시지는 앱에 그대로 준다 */
    fun content() = DiaryContent(
        body = body.textOrNull("body")?.let(::decode),
        photoHash = photoHash.textOrNull("photoHash"),
    )

    // 빠진 칸을 null 로 읽으면 앱의 실수가 글을 지운다. 그래서 빠진 것과 null 을 가른다
    private fun JsonNode?.textOrNull(name: String): String? {
        requireNotNull(this) { "$name 가 없습니다. 비우려면 null 을 보내 주세요" }
        if (isNull) return null
        require(isTextual) { "$name 는 글자여야 합니다" }
        return textValue()
    }

    private fun decode(base64: String): ByteArray =
        requireNotNull(runCatching { Base64.getDecoder().decode(base64) }.getOrNull()) { "body 는 base64 여야 합니다" }
}
