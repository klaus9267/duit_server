package duit.server.domain.job.controller

import duit.server.support.RequiresDocker
import org.junit.jupiter.api.DisplayName
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

/** 비트 비교(`bitand`)는 DB 마다 SQL 이 달라, 같은 필터 테스트를 실제 MySQL 에서도 돌린다 */
@RequiresDocker
@Testcontainers
@DisplayName("채용공고 기관 종류·경력·근무 필터 (MySQL)")
class JobPostingTraitFilterMySqlTest : JobPostingTraitFilterIntegrationTest() {

    companion object {
        @Container
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.0")

        @DynamicPropertySource
        @JvmStatic
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", mysql::getJdbcUrl)
            registry.add("spring.datasource.username", mysql::getUsername)
            registry.add("spring.datasource.password", mysql::getPassword)
            registry.add("spring.datasource.driver-class-name") { mysql.driverClassName }
            registry.add("spring.jpa.properties.hibernate.dialect") { "org.hibernate.dialect.MySQLDialect" }
        }
    }
}
