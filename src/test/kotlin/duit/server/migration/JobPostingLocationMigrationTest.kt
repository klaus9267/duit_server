package duit.server.migration

import duit.server.support.RequiresDocker
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.sql.DriverManager
import java.sql.SQLException

@RequiresDocker
@Testcontainers
class JobPostingLocationMigrationTest {

    @Test
    fun `V12 는 주소 좌표와 공고 매핑 테이블을 만들고, 공고를 지우면 매핑도 지워진다`() {
        execute("CREATE TABLE job_postings (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, wanted_auth_no VARCHAR(255) NOT NULL)")

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("11")
            .target("12")
            .load()
            .migrate()

        execute(
            "INSERT INTO job_postings (id, wanted_auth_no) VALUES (1, 'K1')",
            "INSERT INTO address_locations (id, address, status, attempts, created_at, updated_at) VALUES (1, '서울특별시 중구 세종대로 110', 'PENDING', 0, NOW(6), NOW(6))",
            "INSERT INTO job_posting_locations (job_posting_id, address_location_id, updated_at) VALUES (1, 1, NOW(6))",
        )
        assertThatThrownBy {
            execute("INSERT INTO address_locations (address, status, attempts, created_at, updated_at) VALUES ('서울특별시 중구 세종대로 110', 'PENDING', 0, NOW(6), NOW(6))")
        }.isInstanceOf(SQLException::class.java)

        execute("DELETE FROM job_postings WHERE id = 1")
        assertThat(count("SELECT COUNT(*) FROM job_posting_locations")).isZero()
        assertThat(count("SELECT COUNT(*) FROM address_locations")).isEqualTo(1)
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
