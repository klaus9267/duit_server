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
class AdminLoginFailureMigrationTest {

    @Test
    fun `V17 은 관리자 비밀번호 실패 테이블을 만들고, 관리자를 해제하면 기록도 지워진다`() {
        execute(
            "CREATE TABLE admins (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, admin_id VARCHAR(255) NOT NULL)",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("16")
            .target("17")
            .load()
            .migrate()

        execute(
            "INSERT INTO admins (id, admin_id) VALUES (1, 'a'), (2, 'b')",
            "INSERT INTO admin_login_failures (admin_id, ip_address, created_at) VALUES " +
                "(1, '203.0.113.1', NOW(6)), (1, '198.51.100.2', NOW(6)), (2, '203.0.113.1', NOW(6))",
            "DELETE FROM admins WHERE id = 1",
        )

        assertThat(count("SELECT COUNT(*) FROM admin_login_failures")).isEqualTo(1)
        assertThat(count("SELECT COUNT(*) FROM admin_login_failures WHERE admin_id = 2")).isEqualTo(1)
        assertThat(
            count(
                "SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() " +
                    "AND TABLE_NAME = 'admin_login_failures' AND INDEX_NAME = 'idx_admin_login_failures_admin_created'"
            )
        ).isEqualTo(2)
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
