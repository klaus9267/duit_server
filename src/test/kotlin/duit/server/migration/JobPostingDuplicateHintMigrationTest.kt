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
class JobPostingDuplicateHintMigrationTest {

    @Test
    fun `V11 은 중복 힌트 컬럼을 NULL 허용으로 더해 이전 버전 서버의 insert 와 병원 공고를 함께 받는다`() {
        execute(
            """
            CREATE TABLE job_postings (
                id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                wanted_auth_no VARCHAR(255) NOT NULL UNIQUE,
                is_active BIT NOT NULL,
                source_type VARCHAR(30) NOT NULL DEFAULT 'WORK24',
                duplicate_of_id BIGINT NULL
            )
            """.trimIndent(),
            "INSERT INTO job_postings (wanted_auth_no, is_active) VALUES ('K-EXISTING', 1)",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("10")
            .target("11")
            .load()
            .migrate()

        execute(
            // 전환 중 이전 버전 서버는 힌트 없이 insert 한다
            "INSERT INTO job_postings (wanted_auth_no, is_active, source_type) VALUES ('ALIO-1', 1, 'ALIO')",
            "INSERT INTO job_postings (wanted_auth_no, is_active, source_type, duplicate_hint_ids) " +
                "VALUES ('HOSP-0123456789abcdef01234567', 1, 'HOSPITAL', '1,2')",
        )
        assertThat(rows("SELECT wanted_auth_no, source_type, duplicate_hint_ids FROM job_postings ORDER BY id"))
            .containsExactly(
                listOf("K-EXISTING", "WORK24", null),
                listOf("ALIO-1", "ALIO", null),
                listOf("HOSP-0123456789abcdef01234567", "HOSPITAL", "1,2"),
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
