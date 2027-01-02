package duit.server.domain.common.limit

import org.springframework.stereotype.Component
import java.time.Duration

/** 불러 준 짧은 번호나 이름을 넣어 보는 횟수. 잇따라 틀린 사람은 잠시 쉰다 */
@Component
class CodeAttemptLimiter {
    private val byUser = FailureLimiter(maxFailures = 5, window = WINDOW)

    // 병원 와이파이처럼 여러 사람이 한 주소를 함께 쓴다
    private val byIp = FailureLimiter(maxFailures = 100, window = WINDOW)

    /**
     * [find] 가 null 을 주면 틀린 것으로 센다. 찾기 전에 미리 세고 맞으면 되돌린다.
     * 찾은 뒤에 세면 한꺼번에 보낸 번호가 모두 한도를 지나간다
     *
     * @param userId 로그인하지 않았으면 null 이고, 주소로만 센다
     */
    fun <T : Any> attempt(userId: Long?, clientIp: String, find: () -> T?): T? {
        val counted = listOfNotNull(byIp to addressKey(clientIp), userId?.let { byUser to "$it" })
        counted.forEach { (limiter, key) -> limiter.requireAllowed(key) }
        counted.forEach { (limiter, key) -> limiter.count(key) }

        var wrong = false
        try {
            return find().also { wrong = it == null }
        } finally {
            if (!wrong) counted.forEach { (limiter, key) -> limiter.giveBack(key) }
        }
    }

    companion object {
        private val WINDOW = Duration.ofMinutes(10)
    }
}
