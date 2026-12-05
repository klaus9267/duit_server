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
class JobPostingSourceMigrationTest {

    @Test
    fun `V8 은 기존 공고를 고용24로 두고 ENUM 이던 동기화 상태 출처에 잡알리오를 저장할 수 있게 한다`() {
        // 운영처럼 Flyway 도입 전 Hibernate 가 만든 네이티브 ENUM 컬럼
        execute(
            """
            CREATE TABLE job_sync_states (
                source_type ENUM('WORK24') NOT NULL PRIMARY KEY,
                last_synced_at DATETIME(6) NOT NULL,
                last_full_sync_at DATETIME(6)
            )
            """.trimIndent(),
            """
            CREATE TABLE job_postings (
                id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                wanted_auth_no VARCHAR(255) NOT NULL UNIQUE,
                is_active BIT NOT NULL
            )
            """.trimIndent(),
            "INSERT INTO job_sync_states (source_type, last_synced_at) VALUES ('WORK24', '2026-11-16 09:00:00')",
            "INSERT INTO job_postings (wanted_auth_no, is_active) VALUES ('K-EXISTING', 1)",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("7")
            .target("8")
            .load()
            .migrate()

        execute(
            "INSERT INTO job_sync_states (source_type, last_synced_at) VALUES ('ALIO', '2026-11-16 09:00:00')",
            // 전환 중 이전 버전 서버는 source_type 없이 insert 한다
            "INSERT INTO job_postings (wanted_auth_no, is_active) VALUES ('K-OLD-SERVER', 1)",
            "INSERT INTO job_postings (wanted_auth_no, is_active, source_type, duplicate_of_id) VALUES ('ALIO-1', 1, 'ALIO', 1)",
        )
        assertThat(rows("SELECT source_type FROM job_sync_states ORDER BY source_type"))
            .containsExactly(listOf("ALIO"), listOf("WORK24"))
        assertThat(rows("SELECT wanted_auth_no, source_type, duplicate_of_id FROM job_postings ORDER BY id"))
            .containsExactly(
                listOf("K-EXISTING", "WORK24", null),
                listOf("K-OLD-SERVER", "WORK24", null),
                listOf("ALIO-1", "ALIO", 1L),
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
