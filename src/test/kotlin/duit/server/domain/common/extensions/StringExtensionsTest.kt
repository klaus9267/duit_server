package duit.server.domain.common.extensions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@DisplayName("StringExtensions")
class StringExtensionsTest {

    @Test
    fun `짧은 글은 그대로 두고 긴 글은 줄임표까지 정해 준 길이로 줄인다`() {
        assertThat("가람대학교병원".ellipsize(7)).isEqualTo("가람대학교병원")
        assertThat("가람대학교병원".ellipsize(5)).isEqualTo("가람대학…")
        assertThat("가람 대학교".ellipsize(4)).isEqualTo("가람…")
    }

    @Test
    fun `그림 문자의 가운데를 자르지 않는다`() {
        val text = "가나🔔다라"

        assertThat(text.ellipsize(4)).isEqualTo("가나…")
        assertThat(text.ellipsize(5)).isEqualTo("가나🔔…")
    }

    @ParameterizedTest
    @MethodSource("names")
    fun `사람이 적은 이름을 한 줄로 다듬는다`(typed: String, expected: String) {
        assertThat(typed.tidied()).isEqualTo(expected)
    }

    companion object {
        @JvmStatic
        fun names(): List<Array<String>> = listOf(
            arrayOf("  강채린  ", "강채린"),
            arrayOf("강\n채\t린", "강 채 린"),
            arrayOf("강   채린", "강 채린"),
            // 폭이 없는 글자와 글 방향을 뒤집는 글자
            arrayOf("강\u200B채\u202E린\uFEFF", "강채린"),
            // 한글 채움 문자만 적은 이름은 비어 있는 이름이다
            arrayOf("\u3164\u3164", ""),
            arrayOf("\u200D", ""),
            // 가족 그림 문자는 이어 붙이는 글자가 있어야 하나로 보인다
            arrayOf("👨\u200D👩\u200D👧 가족", "👨\u200D👩\u200D👧 가족"),
        )
    }
}
