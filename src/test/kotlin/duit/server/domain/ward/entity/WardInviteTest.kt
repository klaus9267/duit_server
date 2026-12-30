package duit.server.domain.ward.entity

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDateTime

@DisplayName("WardInvite - 병동 초대")
class WardInviteTest {

    private val now = LocalDateTime.of(2026, 12, 27, 9, 0)

    @Test
    fun `7일 동안 열려 있고, 만들 때마다 다르다`() {
        val invite = WardInvite.issue(now)

        assertThat(invite.isOpen(now.plusDays(7).minusSeconds(1))).isTrue()
        assertThat(invite.isOpen(now.plusDays(7))).isFalse()
        assertThat(WardInvite.codeOf(invite.code)).isEqualTo(invite.code)
        assertThat(List(100) { WardInvite.issue(now) }.flatMap { listOf(it.code, it.token) }.toSet()).hasSize(200)
    }

    @Test
    fun `소문자와 사이의 빈칸, 줄표는 알아서 읽는다`() {
        assertThat(WardInvite.codeOf(" 724-k9p ")).isEqualTo("724K9P")
    }

    @ParameterizedTest(name = "‘{0}’")
    @ValueSource(strings = ["724K9", "724K9PP", "724K9O", "724K91", "가나다라마바", "７２４K9P"])
    fun `코드일 수 없는 글은 찾아보지 않는다`(typed: String) {
        assertThat(WardInvite.codeOf(typed)).isNull()
    }
}
