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
        /**
         * 표 크기 통계를 갱신하지 않게 해, MySQL 이 언제나 막 만든 빈 표로 알게 한다. 통계가 언제 갱신되느냐에 따라 읽는 방법과 잠그는 행이 달라져
         * 같은 시험이 될 때도 있고 안 될 때도 있었다. 이러면 늘 가장 넓게 잠그는 쪽으로 시험한다. 새 표를 배포한 직후와 같다
         */
        private val mysql: MySQLContainer<*> by lazy {
            MySQLContainer("mysql:8.0")
                .withInitScript("db/baseline/mysql-schema-v12.sql")
                .withCommand("--innodb-stats-auto-recalc=OFF")
                .apply { start() }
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
