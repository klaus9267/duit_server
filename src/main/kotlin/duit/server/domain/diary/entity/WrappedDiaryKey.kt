package duit.server.domain.diary.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/**
 * 비밀번호나 복구 코드로 감싼 일지 열쇠. 감싸고 푸는 일은 폰이 한다. 서버는 비밀번호를 모르고, 받은 그대로 돌려줄 뿐이다.
 *
 * [salt], [memoryKib], [iterations], [parallelism] 은 비밀번호에서 감쌀 열쇠를 만드는 Argon2id 의 값이다
 */
@Embeddable
data class WrappedDiaryKey(
    @Column(nullable = false, length = MAX_SALT_BYTES)
    val salt: ByteArray,

    @Column(nullable = false)
    val memoryKib: Int,

    @Column(nullable = false)
    val iterations: Int,

    @Column(nullable = false)
    val parallelism: Int,

    @Column(nullable = false, length = MAX_WRAPPED_KEY_BYTES)
    val wrappedKey: ByteArray,
) {
    // 배열은 내용으로 견줘야 다시 보낸 열쇠를 알아본다
    override fun equals(other: Any?): Boolean =
        this === other || other is WrappedDiaryKey &&
            memoryKib == other.memoryKib && iterations == other.iterations && parallelism == other.parallelism &&
            salt.contentEquals(other.salt) && wrappedKey.contentEquals(other.wrappedKey)

    override fun hashCode(): Int = wrappedKey.contentHashCode()

    companion object {
        const val MIN_SALT_BYTES = 16
        const val MAX_SALT_BYTES = 64
        const val MIN_WRAPPED_KEY_BYTES = 48
        const val MAX_WRAPPED_KEY_BYTES = 128
        const val MIN_MEMORY_KIB = 19_456
        const val MAX_MEMORY_KIB = 1_048_576
        const val MIN_ITERATIONS = 2
        const val MAX_ITERATIONS = 20
        const val MIN_PARALLELISM = 1
        const val MAX_PARALLELISM = 8
    }
}
