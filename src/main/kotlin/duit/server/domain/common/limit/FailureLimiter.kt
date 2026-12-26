package duit.server.domain.common.limit

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * 번호를 잇따라 틀리면 잠시 쉬게 한다. 처음 틀린 때부터 [window] 안에 [maxFailures] 번 틀리면 그 시간이 지날 때까지 429 로 답한다.
 *
 * 서버 메모리에만 센다. 서버가 여럿이거나 다시 뜨면 그만큼 더 틀릴 수 있지만, 막으려는 것은 자동으로 번호를 훑는 일이라 넉넉하다
 */
class FailureLimiter(
    private val maxFailures: Int,
    private val window: Duration,
) {
    private val failures = ConcurrentHashMap<String, Failures>()

    fun requireAllowed(key: String, now: Instant = Instant.now()) {
        val until = failures[key]?.takeIf { it.count >= maxFailures }?.until ?: return
        if (now < until) throw ApiException(ErrorCode.TOO_MANY_ATTEMPTS, retryAfterSeconds = Duration.between(now, until).toSeconds() + 1)
    }

    fun recordFailure(key: String, now: Instant = Instant.now()) {
        if (failures.size >= MAX_KEYS) failures.values.removeIf { it.until <= now }
        failures.compute(key) { _, before ->
            before?.takeIf { now < it.until }?.let { it.copy(count = it.count + 1) } ?: Failures(1, now + window)
        }
    }

    private data class Failures(val count: Int, val until: Instant)

    companion object {
        /** 이만큼 쌓이면 지난 것을 치운다 */
        private const val MAX_KEYS = 10_000
    }
}
