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
class VolunteerSyncStateResetMigrationTest {

    @Test
    fun `V16 은 첫 수집 장애 때 성공으로 남은 외부 수집 기록과 알림 기준선만 지운다`() {
        // V15 의 volunteer_sync_states. 운영 03:18 첫 수집(1365·VMS 를 읽지 못함), 03:36 수정 배포 뒤 정상 실행이 섞인 상태
        execute(
            """
            CREATE TABLE volunteer_sync_states (
                task              VARCHAR(30)  NOT NULL,
                last_started_at   DATETIME(6)  NULL,
                last_succeeded_at DATETIME(6)  NULL,
                last_failed_at    DATETIME(6)  NULL,
                last_error        VARCHAR(500) NULL,
                PRIMARY KEY (task)
            )
            """.trimIndent(),
            "INSERT INTO volunteer_sync_states (task, last_started_at, last_succeeded_at) VALUES " +
                "('DUIT_EVENTS', '2026-12-20 03:48:47', '2026-12-20 03:48:47'), " +
                "('STATUS', '2026-12-20 03:48:47', '2026-12-20 03:48:47'), " +
                "('NOTIFY', '2026-12-20 03:48:47', '2026-12-20 03:48:47'), " +
                "('V1365_LIST', '2026-12-20 04:17:40', '2026-12-20 04:18:30'), " +
                "('V1365_DETAIL', '2026-12-20 04:08:40', '2026-12-20 04:08:40'), " +
                "('VMS_CENTERS', '2026-12-20 03:18:31', '2026-12-20 03:18:31'), " +
                "('VMS_LIST', '2026-12-20 03:18:31', '2026-12-20 03:18:39'), " +
                "('VMS_CLOSED', '2026-12-20 03:18:39', '2026-12-20 03:18:47'), " +
                "('VMS_DETAIL', '2026-12-20 03:18:47', '2026-12-20 03:18:47')",
        )

        migrate()

        assertThat(rows("SELECT task FROM volunteer_sync_states ORDER BY task").map { it[0] })
            .containsExactly("DUIT_EVENTS", "STATUS", "V1365_DETAIL", "V1365_LIST")
    }

    private fun migrate() {
        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("15")
            .target("16")
            .load()
            .migrate()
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
