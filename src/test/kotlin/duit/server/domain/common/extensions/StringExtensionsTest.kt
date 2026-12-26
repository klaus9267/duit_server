package duit.server.domain.common.extensions

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("String.ellipsize")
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
}
