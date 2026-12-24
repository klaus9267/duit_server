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
class JobPostingTraitsMigrationTest {

    @Test
    fun `V23 은 특징 컬럼을 NULL 허용으로 더해 이전 버전 서버의 insert 를 그대로 받는다`() {
        execute(
            "CREATE TABLE job_postings (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, wanted_auth_no VARCHAR(255) NOT NULL UNIQUE)",
            "INSERT INTO job_postings (wanted_auth_no) VALUES ('K-EXISTING')",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("22")
            .target("23")
            .load()
            .migrate()

        execute(
            "INSERT INTO job_postings (wanted_auth_no) VALUES ('K-OLD-SERVER')",
            "INSERT INTO job_postings (wanted_auth_no, facility_type, career_bits, shift_bits) VALUES ('K-NEW', 'CARE_FACILITY', 63, 254)",
        )
        assertThat(rows("SELECT wanted_auth_no, facility_type, career_bits, shift_bits FROM job_postings ORDER BY id"))
            .containsExactly(
                listOf("K-EXISTING", null, null, null),
                listOf("K-OLD-SERVER", null, null, null),
                listOf("K-NEW", "CARE_FACILITY", 63, 254),
            )
    }

    private fun execute(vararg sqls: String) {
        connection().use { connection ->
            connection.createStatement().use { statement -> sqls.forEach(statement::execute) }
        }
    }

    private fun rows(sql: String): List<List<Any?>> =
        connection().use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { resultSet ->
                    val columnCount = resultSet.metaData.columnCount
                    generateSequence { if (resultSet.next()) (1..columnCount).map(resultSet::getObject) else null }
                        .toList()
                }
            }
        }

    private fun connection() = DriverManager.getConnection(mysql.jdbcUrl, mysql.username, mysql.password)

    companion object {
        @Container
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.0")
    }
}
