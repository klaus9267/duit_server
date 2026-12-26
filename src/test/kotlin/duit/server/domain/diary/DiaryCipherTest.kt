package duit.server.domain.diary

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.Base64
import java.util.HexFormat

/** `rules/duty-space.md` 의 "맞춰 볼 값". 앱은 이 값으로 다른 앱과 똑같이 잠그는지 확인한다. 문서의 값을 고치면 여기도 고친다 */
@DisplayName("일지를 잠그는 방법")
class DiaryCipherTest {

    private val nonce = HexFormat.of().parseHex("000102030405060708090a0b")
    private val cipher = DiaryCipher("0f8fad5b-d9cb-469f-a165-70867728950e", diaryKey = ByteArray(32) { it.toByte() })

    @Test
    fun `장의 ID 와 잠근 글이 문서의 값과 같다`() {
        val id = cipher.entryId("NURSE", "2026-12-26")
        val content = """{"role":"NURSE","date":"2026-12-26","text":"첫 야간"}"""

        assertThat(id).isEqualTo("l9oWQlStx03jsGD74ITxyg")
        assertThat(base64(cipher.lockEntry(id, content, nonce))).isEqualTo(
            "AQABAgMEBQYHCAkKCzwgpHSpgOAhrw/C2eKsWkGhsuZAlVllXgpX17MwWDKfMyaM0I21d+AAhkXPZDWDGALM3GfqUoGnRCwcyxPiVWEFwI61webrqA=="
        )
        assertThat(cipher.unlockEntry(id, cipher.lockEntry(id, content))).isEqualTo(content)
    }

    @Test
    fun `비밀번호와 복구 코드로 감싼 열쇠가 문서의 값과 같다`() {
        // 문서에 적은 비밀번호와 복구 코드에서 Argon2id 로 만든 열쇠
        val fromPassword = HexFormat.of().parseHex("bab3eba551d240905d6838105efee6029695802725846e3e89acaf4cc740972c")
        val fromRecoveryCode = HexFormat.of().parseHex("c8f57c4d0f876c3212b3da8d669bfe2a7ba1e3fb5c66d0793ba7d2b814518439")

        assertThat(base64(cipher.wrapDiaryKey(fromPassword, "password", nonce)))
            .isEqualTo("AQABAgMEBQYHCAkKC6DLXo4Fz7enCFF9w4E/PSRg/TDVgwulrgQfRjdbVORM7GJ8akyV7Inb1uxbwA0aYw==")
        assertThat(base64(cipher.wrapDiaryKey(fromRecoveryCode, "recovery", nonce)))
            .isEqualTo("AQABAgMEBQYHCAkKC/4zim/jiFRR16Fs2pYumOH/THqG/BczaW2ElFtar0K2NAwN/Q25vDbRV+NWLrA8xQ==")
    }

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
}
