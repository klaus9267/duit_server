package duit.server.domain.diary.dto

import duit.server.domain.diary.entity.WrappedDiaryKey
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.Size

/** 받은 그대로 돌려주므로 요청과 응답이 같은 모양이다. 한도는 앱의 실수로 약한 값이 저장되지 않게 하는 확인이다 */
@Schema(description = "비밀번호나 복구 코드로 감싼 일지 열쇠")
data class WrappedDiaryKeyDto(
    @field:Schema(description = "Argon2id 의 salt (base64). 푼 크기 16~64바이트", example = "3q2+796tvu/erb7v3q2+7w==")
    @field:Size(min = WrappedDiaryKey.MIN_SALT_BYTES, max = WrappedDiaryKey.MAX_SALT_BYTES, message = "salt 는 16~64바이트여야 합니다")
    val salt: ByteArray,

    @field:Schema(description = "Argon2id 의 메모리 (KiB)", example = "65536")
    @field:Min(WrappedDiaryKey.MIN_MEMORY_KIB.toLong(), message = "memoryKib 는 19,456~1,048,576이어야 합니다")
    @field:Max(WrappedDiaryKey.MAX_MEMORY_KIB.toLong(), message = "memoryKib 는 19,456~1,048,576이어야 합니다")
    val memoryKib: Int,

    @field:Schema(description = "Argon2id 의 반복 횟수", example = "3")
    @field:Min(WrappedDiaryKey.MIN_ITERATIONS.toLong(), message = "iterations 는 2~20이어야 합니다")
    @field:Max(WrappedDiaryKey.MAX_ITERATIONS.toLong(), message = "iterations 는 2~20이어야 합니다")
    val iterations: Int,

    @field:Schema(description = "Argon2id 의 병렬 수", example = "1")
    @field:Min(WrappedDiaryKey.MIN_PARALLELISM.toLong(), message = "parallelism 은 1~8이어야 합니다")
    @field:Max(WrappedDiaryKey.MAX_PARALLELISM.toLong(), message = "parallelism 은 1~8이어야 합니다")
    val parallelism: Int,

    @field:Schema(description = "감싼 일지 열쇠 (base64). 푼 크기 48~128바이트")
    @field:Size(
        min = WrappedDiaryKey.MIN_WRAPPED_KEY_BYTES, max = WrappedDiaryKey.MAX_WRAPPED_KEY_BYTES,
        message = "wrappedKey 는 48~128바이트여야 합니다",
    )
    val wrappedKey: ByteArray,
) {
    fun toEntity() = WrappedDiaryKey(salt, memoryKib, iterations, parallelism, wrappedKey)

    companion object {
        fun from(key: WrappedDiaryKey) = WrappedDiaryKeyDto(key.salt, key.memoryKib, key.iterations, key.parallelism, key.wrappedKey)
    }
}
