package duit.server.domain.diary

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * 앱이 일지를 잠그는 방법(`rules/duty-space.md` 의 "잠근 일지")을 그대로 옮긴 것.
 * 서버는 열쇠를 모르고 글을 풀지 않으므로 시험에만 있다
 */
class DiaryCipher(private val vaultId: String, private val diaryKey: ByteArray = Random.nextBytes(32)) {

    /** 같은 날은 어느 기기에서 써도 같은 ID 다 */
    fun entryId(role: String, date: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(diaryKey, "HmacSHA256")) }
        return Base64.getUrlEncoder().encodeToString(mac.doFinal("entry:$role:$date".toByteArray())).take(22)
    }

    fun lockEntry(entryId: String, content: String, nonce: ByteArray = randomNonce()): ByteArray =
        lock(diaryKey, "duit-diary:v1:$vaultId:$entryId", content.toByteArray(), nonce)

    fun unlockEntry(entryId: String, envelope: ByteArray): String =
        String(unlock(diaryKey, "duit-diary:v1:$vaultId:$entryId", envelope))

    fun lockPhoto(webp: ByteArray, nonce: ByteArray = randomNonce()): ByteArray =
        lock(diaryKey, "duit-diary-photo:v1:$vaultId", webp, nonce)

    /** @param wrappingKey 비밀번호(복구 코드)에서 Argon2id 로 만든 열쇠
     *  @param use `password` 나 `recovery` */
    fun wrapDiaryKey(wrappingKey: ByteArray, use: String, nonce: ByteArray = randomNonce()): ByteArray =
        lock(wrappingKey, "duit-diary-key:v1:$vaultId:$use", diaryKey, nonce)

    companion object {
        private const val FORMAT: Byte = 1
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128

        private fun randomNonce() = Random.nextBytes(NONCE_BYTES)

        private fun lock(key: ByteArray, purpose: String, content: ByteArray, nonce: ByteArray): ByteArray =
            byteArrayOf(FORMAT) + nonce + aesGcm(Cipher.ENCRYPT_MODE, key, nonce, purpose).doFinal(content)

        private fun unlock(key: ByteArray, purpose: String, envelope: ByteArray): ByteArray {
            require(envelope[0] == FORMAT)
            val nonce = envelope.copyOfRange(1, 1 + NONCE_BYTES)
            return aesGcm(Cipher.DECRYPT_MODE, key, nonce, purpose).doFinal(envelope, 1 + NONCE_BYTES, envelope.size - 1 - NONCE_BYTES)
        }

        private fun aesGcm(mode: Int, key: ByteArray, nonce: ByteArray, purpose: String): Cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
                updateAAD(purpose.toByteArray())
            }
    }
}
