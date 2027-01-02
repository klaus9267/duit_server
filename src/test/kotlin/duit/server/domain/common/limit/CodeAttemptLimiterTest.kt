package duit.server.domain.common.limit

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("CodeAttemptLimiter")
class CodeAttemptLimiterTest {

    private val limiter = CodeAttemptLimiter()
    private val ip = "203.0.113.1"

    @Test
    fun `다섯 번 틀리면 쉬게 하고, 맞은 것은 세지 않는다`() {
        repeat(20) { assertThat(limiter.attempt(1, ip) { "맞음" }).isEqualTo("맞음") }
        repeat(5) { assertThat(limiter.attempt<String>(1, ip) { null }).isNull() }

        assertThat(assertThrows<ApiException> { limiter.attempt(1, ip) { "맞음" } }.errorCode).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS)
        assertThatCode { limiter.attempt(2, ip) { "맞음" } }.doesNotThrowAnyException()
    }

    @Test
    fun `한꺼번에 넣어 봐도 다섯 번까지만 찾아본다`() {
        val looked = AtomicInteger()

        together(50) {
            runCatching {
                limiter.attempt<String>(1, ip) {
                    looked.incrementAndGet()
                    Thread.sleep(20)
                    null
                }
            }
        }

        assertThat(looked.get()).isEqualTo(5)
    }

    @Test
    fun `찾다가 오류가 나면 틀린 것으로 세지 않는다`() {
        repeat(10) { assertThrows<IllegalStateException> { limiter.attempt<String>(1, ip) { error("DB 오류") } } }

        assertThatCode { limiter.attempt(1, ip) { "맞음" } }.doesNotThrowAnyException()
    }

    @Test
    fun `IPv6 는 앞 64비트가 같으면 한 주소로 센다`() {
        assertThat(addressKey("2001:db8:1:2::1")).isEqualTo(addressKey("2001:db8:1:2:ffff:1:2:3"))
            .isNotEqualTo(addressKey("2001:db8:1:3::1"))
        assertThat(listOf("203.0.113.1", "::ffff:203.0.113.1").map(::addressKey)).containsExactly("203.0.113.1", "::ffff:203.0.113.1")

        repeat(100) { limiter.attempt<String>(null, "2001:db8:1:2::$it") { null } }
        assertThrows<ApiException> { limiter.attempt(null, "2001:db8:1:2::abcd") { "맞음" } }
    }
}
