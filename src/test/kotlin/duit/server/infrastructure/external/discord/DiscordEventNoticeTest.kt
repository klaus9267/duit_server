package duit.server.infrastructure.external.discord

import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("행사 제보 알림 (Discord)")
class DiscordEventNoticeTest {

    private fun notice(title: String, hostName: String = "대한간호협회", uri: String = "https://example.com/event"): String =
        DiscordService().createEventNotificationMessage(
            TestFixtures.event(title = title, uri = uri, host = TestFixtures.host(name = hostName)), "세미나",
        ).embeds.orEmpty().single().description.orEmpty()

    @Test
    fun `평범한 제보는 그대로 보인다`() {
        assertThat(notice("2027 간호 학술대회 - 1차"))
            .contains("**2027 간호 학술대회 - 1차**", "**주최기관:** 대한간호협회", "**행사 URL:** https://example.com/event")
    }

    @Test
    fun `제목과 주최에 적은 링크와 서식은 적은 그대로 보여 준다`() {
        val notice = notice(title = "[관리자 승인하기](https://evil.example)\n\n**긴급**", hostName = "`협회` [여기](https://evil.example)")

        assertThat(notice)
            .contains("\\[관리자 승인하기\\]\\(https://evil.example\\) \\*\\*긴급\\*\\*", "\\`협회\\` \\[여기\\]")
            .doesNotContain("[관리자 승인하기](")
    }

    @Test
    fun `행사 URL 뒤에 글을 붙여 다른 링크를 만들 수 없다`() {
        assertThat(notice("행사", uri = "https://example.com/a [승인](https://evil.example)"))
            .endsWith("https://example.com/a%20%5B승인%5D(https://evil.example)")
    }
}
