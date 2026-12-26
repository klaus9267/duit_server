package duit.server.support

import duit.server.domain.user.entity.User
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import org.testcontainers.containers.MySQLContainer
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 운영과 같은 MySQL 에서 도는 통합 테스트. 운영 스키마(V12) 위에 마지막 마이그레이션까지 올리고 엔티티를 운영처럼 `validate` 로 검증한다.
 * 잠금, INSERT IGNORE, 동시 요청처럼 H2 와 다르게 동작할 수 있는 것을 확인한다.
 * 컨테이너와 스프링 컨텍스트는 상속한 테스트끼리 함께 쓰고, 실제로 커밋하므로 만든 회원을 테스트가 끝날 때 지운다
 */
@RequiresDocker
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class MySqlIntegrationTestSupport : IntegrationTestSupport() {

    @Autowired
    protected lateinit var transactionTemplate: TransactionTemplate

    private val userIds = mutableListOf<Long>()

    protected fun createUser(nickname: String = "회원"): Long {
        val name = "$nickname-${UUID.randomUUID().toString().take(8)}"
        val user: User = TestFixtures.user(nickname = name, providerId = name)
        transactionTemplate.executeWithoutResult { entityManager.persist(user) }
        return user.id!!.also(userIds::add)
    }

    @AfterEach
    fun deleteCreatedUsers() {
        transactionTemplate.executeWithoutResult {
            userIds.forEach { entityManager.createNativeQuery("DELETE FROM users WHERE id = :id").setParameter("id", it).executeUpdate() }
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

    companion object {
        private val mysql: MySQLContainer<*> by lazy {
            MySQLContainer("mysql:8.0").withInitScript("db/baseline/mysql-schema-v12.sql").apply { start() }
        }

        @DynamicPropertySource
        @JvmStatic
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { mysql.jdbcUrl }
            registry.add("spring.datasource.username") { mysql.username }
            registry.add("spring.datasource.password") { mysql.password }
            registry.add("spring.datasource.driver-class-name") { mysql.driverClassName }
            registry.add("spring.jpa.properties.hibernate.dialect") { "org.hibernate.dialect.MySQLDialect" }
            registry.add("spring.jpa.hibernate.ddl-auto") { "validate" }
            registry.add("spring.flyway.enabled") { "true" }
            registry.add("spring.flyway.locations") { "classpath:db/migration" }
            registry.add("spring.flyway.baseline-on-migrate") { "true" }
            registry.add("spring.flyway.baseline-version") { "12" }
        }
    }
}
