package duit.server.support

import duit.server.application.security.DeviceSession
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.user.entity.User
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 요청마다 실제로 커밋하는 통합 테스트. 커밋 뒤에 하는 일, 요청 사이에 남는 상태, 동시 요청을 확인한다.
 * 만든 회원은 테스트가 끝날 때 지운다. 회원을 가리키는 행은 함께 지워진다
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class CommittedIntegrationTestSupport : IntegrationTestSupport() {

    @Autowired
    protected lateinit var transactionTemplate: TransactionTemplate

    private val userIds = mutableListOf<Long>()

    protected fun createUser(nickname: String = "회원"): Long {
        val name = "$nickname-${UUID.randomUUID().toString().take(8)}"
        val user: User = TestFixtures.user(nickname = name, providerId = name)
        transactionTemplate.executeWithoutResult { entityManager.persist(user) }
        return user.id!!.also(userIds::add)
    }

    /** [userId] 가 로그인한 기기. [authHeader] 에 넘기면 그 기기의 토큰이 된다 */
    protected fun createDevice(userId: Long, name: String = "iPhone", pushToken: String? = null): DeviceSession =
        transactionTemplate.execute {
            val user = entityManager.find(User::class.java, userId)
            val device = LoginDevice(
                user = user, deviceKey = UUID.randomUUID().toString(), name = name, platform = DevicePlatform.IPHONE,
                authTime = 0, openedAt = LocalDateTime.now().minusDays(1),
            ).also(entityManager::persist)
            pushToken?.let { user.registerDeviceToken(it, device) }
            device.session
        }!!

    protected fun authHeader(userId: Long, device: DeviceSession): String =
        "Bearer ${jwtTokenProvider.createAccessToken(userId, device)}"

    @AfterEach
    fun deleteCreatedUsers() {
        transactionTemplate.executeWithoutResult {
            userIds.forEach { userId ->
                // 푸시 토큰의 외래키에는 ON DELETE CASCADE 가 없다
                listOf("DELETE FROM user_device_tokens WHERE user_id = :id", "DELETE FROM users WHERE id = :id").forEach {
                    entityManager.createNativeQuery(it).setParameter("id", userId).executeUpdate()
                }
            }
        }
        userIds.clear()
    }

    /** [count] 개의 스레드가 한꺼번에 [action] 을 한다. 결과(실패하면 예외)를 모두 모아 준다 */
    protected fun <T> concurrently(count: Int, action: (Int) -> T): List<Result<T>> {
        val executor = Executors.newFixedThreadPool(count)
        try {
            val ready = CountDownLatch(count)
            val start = CountDownLatch(1)
            val futures = (0 until count).map { index ->
                executor.submit(Callable {
                    ready.countDown()
                    start.await()
                    runCatching { action(index) }
                })
            }
            ready.await(10, TimeUnit.SECONDS)
            start.countDown()
            return futures.map { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
    }
}
