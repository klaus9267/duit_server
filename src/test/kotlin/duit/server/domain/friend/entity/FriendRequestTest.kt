package duit.server.domain.friend.entity

import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("FriendRequest")
class FriendRequestTest {

    private val now = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val request = FriendRequest(requester = TestFixtures.user(), receiver = TestFixtures.user(), requestedAt = now)

    @Test
    fun `30일 동안 답을 기다린다`() {
        assertThat(request.isAnswerable(now.plusDays(30).minusSeconds(1))).isTrue()
        assertThat(request.isAnswerable(now.plusDays(30))).isFalse()
        assertThat(request.isWaiting(now.plusDays(30))).isFalse()
    }

    @Test
    fun `거절하면 받는 사람은 답할 수 없지만 보낸 사람은 계속 기다린다`() {
        request.decline(now)

        assertThat(request.isAnswerable(now)).isFalse()
        assertThat(request.isWaiting(now)).isTrue()
    }

    @Test
    fun `거절당한 사람이 거두고 다시 보내도 30일 동안은 거절한 그대로다`() {
        request.decline(now)
        request.cancel()

        request.requestAgain(now.plusDays(1))
        assertThat(request.isWaiting(now.plusDays(1))).isTrue()
        assertThat(request.isAnswerable(now.plusDays(1))).isFalse()
        assertThat(request.takeNotice(now.plusDays(1))).isFalse()

        request.requestAgain(now.plusDays(30))
        assertThat(request.isAnswerable(now.plusDays(30))).isTrue()
        assertThat(request.takeNotice(now.plusDays(30))).isTrue()
    }

    @Test
    fun `거두고 다시 보내기를 되풀이해도 하루에 한 번만 알린다`() {
        assertThat(request.takeNotice(now)).isTrue()

        request.cancel()
        request.requestAgain(now.plusHours(1))
        assertThat(request.takeNotice(now.plusHours(1))).isFalse()
        assertThat(request.takeNotice(now.plusDays(1))).isTrue()
    }
}
