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
class AlarmSubscriptionLabelMigrationTest {

    @Test
    fun `V9 는 기존 알람을 그대로 두고 구독 사유 컬럼과 생성 시각 인덱스를 더한다`() {
        // V8 까지 적용된 운영 alarms (V2·V3 이후 모양)
        execute(
            """
            CREATE TABLE alarms (
                id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                user_id BIGINT NOT NULL,
                event_id BIGINT NULL,
                job_posting_id BIGINT NULL,
                type VARCHAR(50) NOT NULL,
                is_read BIT NOT NULL,
                created_at DATETIME(6),
                CONSTRAINT uk_user_event_type UNIQUE (user_id, event_id, type)
            )
            """.trimIndent(),
            "INSERT INTO alarms (user_id, event_id, type, is_read, created_at) VALUES (1, 10, 'EVENT_START', 0, '2026-12-11 22:00:00')",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("8")
            .target("9")
            .load()
            .migrate()

        execute(
            // 전환 중 이전 버전 서버는 subscription_label 없이 insert 한다
            "INSERT INTO alarms (user_id, job_posting_id, type, is_read, created_at) VALUES (1, 20, 'JOB_SUBSCRIPTION_KEYWORD', 0, '2026-12-11 23:00:00')",
            "INSERT INTO alarms (user_id, job_posting_id, type, is_read, created_at, subscription_label) " +
                "VALUES (2, 20, 'JOB_SUBSCRIPTION_COMPANY', 0, '2026-12-12 07:00:00', '${"가".repeat(100)}')",
        )
        assertThat(rows("SELECT type, subscription_label FROM alarms ORDER BY id"))
            .containsExactly(
                listOf("EVENT_START", null),
                listOf("JOB_SUBSCRIPTION_KEYWORD", null),
                listOf("JOB_SUBSCRIPTION_COMPANY", "가".repeat(100)),
            )
        assertThat(rows("SHOW INDEX FROM alarms WHERE Key_name = 'idx_alarms_created_at'").map { it[4] })
            .containsExactly("created_at")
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
