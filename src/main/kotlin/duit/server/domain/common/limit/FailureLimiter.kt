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
    /** 쉬라고 하는 말. 주지 않으면 여러 번 틀렸다고 한다 */
    private val message: String? = null,
) {
    private val failures = ConcurrentHashMap<String, Failures>()

    fun requireAllowed(key: String, now: Instant = Instant.now()) {
        val until = failures[key]?.takeIf { it.count >= maxFailures }?.until ?: return
        if (now < until) throw ApiException(ErrorCode.TOO_MANY_ATTEMPTS, message, retryAfterSeconds = Duration.between(now, until).toSeconds() + 1)
    }

    /** 하기 전에 미리 센다. 맞은 것이라도 자꾸 하면 부담이 되는 일에 쓴다. 한꺼번에 와도 [maxFailures] 번까지만 지나간다 */
    fun count(key: String, now: Instant = Instant.now()) {
        requireAllowed(key, now)
        // 확인한 뒤에 다른 요청이 먼저 한도를 채웠을 수 있다
        if (recordFailure(key, now) > maxFailures) requireAllowed(key, now)
    }

    /** [count] 로 미리 센 한 번을 되돌린다 */
    fun giveBack(key: String) {
        failures.computeIfPresent(key) { _, counted -> counted.copy(count = counted.count - 1).takeIf { it.count > 0 } }
    }

    /** @return 이번까지 센 횟수 */
    fun recordFailure(key: String, now: Instant = Instant.now()): Int {
        if (failures.size >= MAX_KEYS) makeRoom(now)
        return failures.compute(key) { _, before ->
            before?.takeIf { now < it.until }?.let { it.copy(count = it.count + 1) } ?: Failures(1, now + window)
        }!!.count
    }

    // 지난 것을 치운다. 그래도 가득하면(주소를 바꿔 가며 쏟아 붓는 요청) 일부를 버려 메모리가 끝없이 늘지 않게 한다
    private fun makeRoom(now: Instant) {
        failures.values.removeIf { it.until <= now }
        if (failures.size >= MAX_KEYS) failures.keys.take(MAX_KEYS / 10).forEach(failures::remove)
    }

    private data class Failures(val count: Int, val until: Instant)

    companion object {
        internal const val MAX_KEYS = 10_000
    }
}
