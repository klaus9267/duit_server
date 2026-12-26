package duit.server.domain.common.limit

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Duration
import java.time.Instant

@DisplayName("FailureLimiter")
class FailureLimiterTest {

    private val limiter = FailureLimiter(maxFailures = 3, window = Duration.ofMinutes(10))
    private val now = Instant.parse("2026-12-26T00:00:00Z")

    @Test
    fun `정한 만큼 틀리면 처음 틀린 때부터 10분이 지날 때까지 쉬게 한다`() {
        repeat(3) {
            limiter.requireAllowed("1", now.plusSeconds(it * 60L))
            limiter.recordFailure("1", now.plusSeconds(it * 60L))
        }

        val refused = assertThrows<ApiException> { limiter.requireAllowed("1", now.plusSeconds(180)) }
        assertThat(refused.errorCode).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS)
        assertThat(refused.retryAfterSeconds).isEqualTo(421)
        assertThatCode { limiter.requireAllowed("1", now.plusSeconds(600)) }.doesNotThrowAnyException()
        assertThatCode { limiter.requireAllowed("2", now.plusSeconds(180)) }.doesNotThrowAnyException()
    }

    @Test
    fun `시간이 지난 뒤에 틀리면 처음부터 센다`() {
        repeat(3) { limiter.recordFailure("1", now) }

        limiter.recordFailure("1", now.plusSeconds(600))

        assertThatCode { limiter.requireAllowed("1", now.plusSeconds(601)) }.doesNotThrowAnyException()
    }
}
