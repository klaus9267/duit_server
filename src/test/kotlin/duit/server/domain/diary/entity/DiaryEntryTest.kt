package duit.server.domain.diary.entity

import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("DiaryEntry, DiaryContent")
class DiaryEntryTest {

    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val photoHash = "ab".repeat(32)

    @Test
    fun `고칠 때마다 version 이 하나씩 오르고, 지웠다가 다시 써도 이어진다`() {
        val entry = DiaryEntry(DiaryEntryId(1, "a".repeat(22)), TestFixtures.user(), content(1, photoHash), revision = 7, now)
        assertThat(entry.version).isEqualTo(1)
        assertThat(entry.deleted).isFalse()

        entry.rewrite(DiaryContent(null, photoHash), revision = 8, now.plusMinutes(1))
        assertThat(entry.version).isEqualTo(2)
        assertThat(entry.revision).isEqualTo(8)
        assertThat(entry.deleted).isTrue()
        assertThat(entry.body).isNull()
        assertThat(entry.photoHash).isNull()
        assertThat(entry.savedAt).isEqualTo(now.plusMinutes(1))

        entry.rewrite(content(2), revision = 9, now)
        assertThat(entry.version).isEqualTo(3)
        assertThat(entry.deleted).isFalse()
    }

    @Test
    fun `글과 사진이 모두 같아야 같은 내용이다`() {
        val entry = DiaryEntry(DiaryEntryId(1, "a".repeat(22)), TestFixtures.user(), content(1, photoHash), revision = 1, now)

        assertThat(entry.has(content(1, photoHash))).isTrue()
        assertThat(entry.has(content(2, photoHash))).isFalse()
        assertThat(entry.has(content(1))).isFalse()
        assertThat(entry.has(DiaryContent(null, null))).isFalse()
    }

    @Test
    fun `앱에서 잠근 모양이 아니거나 너무 긴 글은 받지 않는다`() {
        DiaryContent(ByteArray(29).also { it[0] = 1 }, null)
        DiaryContent(ByteArray(DiaryContent.MAX_BODY_BYTES).also { it[0] = 1 }, null)

        listOf(ByteArray(0), ByteArray(28).also { it[0] = 1 }, ByteArray(100), """{"text":"잠그지 않은 긴 글"}""".toByteArray()).forEach {
            assertThatThrownBy { DiaryContent(it, null) }.hasMessage("앱에서 잠근 내용이 아닙니다")
        }
        assertThatThrownBy { DiaryContent(ByteArray(DiaryContent.MAX_BODY_BYTES + 1).also { it[0] = 1 }, null) }
            .hasMessage("한 장은 64KB까지 쓸 수 있습니다")
        assertThatThrownBy { content(1, "AB".repeat(32)) }.hasMessage("사진의 해시가 아닙니다")
    }

    @Test
    fun `장의 ID 는 영문, 숫자, -_ 16~43자다`() {
        listOf("a".repeat(16), "Az09-_".repeat(7), "a".repeat(43)).forEach(DiaryEntry::requireValidId)

        listOf("", "a".repeat(15), "a".repeat(44), "2026-12-26 의 일지 a", "a".repeat(20) + "\n").forEach {
            assertThatThrownBy { DiaryEntry.requireValidId(it) }.isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun `감싼 열쇠는 배열의 내용까지 같아야 같다`() {
        fun key(seed: Byte = 1, memoryKib: Int = 65_536) = WrappedDiaryKey(ByteArray(16) { seed }, memoryKib, 3, 1, ByteArray(61) { seed })

        assertThat(key()).isEqualTo(key()).hasSameHashCodeAs(key())
        assertThat(key()).isNotEqualTo(key(seed = 2)).isNotEqualTo(key(memoryKib = 19_456))
        assertThat(key()).isNotEqualTo(key().copy(iterations = 4)).isNotEqualTo(key().copy(parallelism = 2))
    }

    private fun content(seed: Byte, photoHash: String? = null) =
        DiaryContent(ByteArray(40) { seed }.also { it[0] = 1 }, photoHash)
}
