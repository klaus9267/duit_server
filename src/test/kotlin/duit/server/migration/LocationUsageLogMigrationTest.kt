package duit.server.migration

import duit.server.support.RequiresDocker
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.sql.DriverManager

@RequiresDocker
@Testcontainers
class LocationUsageLogMigrationTest {

    @Test
    fun `V14 는 위치정보 이용사실 확인자료 테이블을 만들고, 회원을 지우면 기록도 지워진다`() {
        execute("CREATE TABLE users (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, nickname VARCHAR(255) NOT NULL)")

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("13")
            .target("14")
            .load()
            .migrate()

        execute(
            "INSERT INTO users (id, nickname) VALUES (1, 'a'), (2, 'b')",
            "INSERT INTO location_usage_logs (user_id, purpose, used_at) VALUES (1, 'JOB_POSTING_SEARCH', NOW(6)), (2, 'JOB_POSTING_SEARCH', NOW(6))",
            "DELETE FROM users WHERE id = 1",
        )

        assertThat(count("SELECT COUNT(*) FROM location_usage_logs")).isEqualTo(1)
        assertThat(count("SELECT COUNT(*) FROM location_usage_logs WHERE user_id = 2")).isEqualTo(1)
    }

    private fun execute(vararg sqls: String) =
        DriverManager.getConnection(mysql.jdbcUrl, mysql.username, mysql.password).use { connection ->
            connection.createStatement().use { statement -> sqls.forEach(statement::execute) }
        }

    private fun count(sql: String): Long =
        DriverManager.getConnection(mysql.jdbcUrl, mysql.username, mysql.password).use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { it.next(); it.getLong(1) }
            }
        }

    companion object {
        @Container
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.0")
    }
}
