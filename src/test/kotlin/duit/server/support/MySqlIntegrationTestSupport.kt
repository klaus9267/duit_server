package duit.server.support

import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.MySQLContainer

/**
 * 운영과 같은 MySQL 에서 도는 통합 테스트. 운영 스키마(V12) 위에 마지막 마이그레이션까지 올리고 엔티티를 운영처럼 `validate` 로 검증한다.
 * 잠금, ON DUPLICATE KEY, 글자 비교 규칙처럼 H2 와 다르게 동작할 수 있는 것을 확인한다.
 * 컨테이너와 스프링 컨텍스트는 상속한 테스트끼리 함께 쓴다
 */
@RequiresDocker
abstract class MySqlIntegrationTestSupport : CommittedIntegrationTestSupport() {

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
