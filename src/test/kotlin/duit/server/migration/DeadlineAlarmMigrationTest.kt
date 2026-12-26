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
import java.sql.SQLIntegrityConstraintViolationException

@RequiresDocker
@Testcontainers
class DeadlineAlarmMigrationTest {

    @Test
    fun `V26 은 기존 알람과 공고를 그대로 두고, 이전 버전 서버의 insert 도 받는다`() {
        execute(
            "CREATE TABLE users (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY)",
            "CREATE TABLE job_postings (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, wanted_auth_no VARCHAR(255) NOT NULL UNIQUE)",
            "CREATE TABLE alarms (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, type VARCHAR(50) NOT NULL, is_read BIT(1) NOT NULL)",
            "INSERT INTO users (id) VALUES (1), (2)",
            "INSERT INTO job_postings (wanted_auth_no) VALUES ('K-EXISTING')",
            "INSERT INTO alarms (user_id, type, is_read) VALUES (1, 'RECRUITMENT_END', 1)",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("25")
            .target("26")
            .load()
            .migrate()

        // 전환 중에는 새 열을 모르는 이전 버전 서버도 공고와 알람을 넣는다
        execute(
            "INSERT INTO job_postings (wanted_auth_no) VALUES ('K-OLD-SERVER')",
            "INSERT INTO job_postings (wanted_auth_no, application_start_on) VALUES ('HOSP-NEW', '2026-12-28')",
            "INSERT INTO alarms (user_id, type, is_read) VALUES (2, 'EVENT_START', 0)",
            "INSERT INTO alarms (user_id, type, is_read, title, body, link) VALUES (2, 'JOB_CHANGED', 0, '공고 내용이 바뀌었어요', '지원 자격', '/jobs/1')",
        )
        assertThat(rows("SELECT wanted_auth_no, CAST(application_start_on AS CHAR) FROM job_postings ORDER BY id")).containsExactly(
            listOf("K-EXISTING", null),
            listOf("K-OLD-SERVER", null),
            listOf("HOSP-NEW", "2026-12-28"),
        )
        assertThat(rows("SELECT user_id, type, is_read, title, body, link FROM alarms ORDER BY id")).containsExactly(
            listOf(1L, "RECRUITMENT_END", true, null, null, null),
            listOf(2L, "EVENT_START", false, null, null, null),
            listOf(2L, "JOB_CHANGED", false, "공고 내용이 바뀌었어요", "지원 자격", "/jobs/1"),
        )

        // 설정은 회원마다 한 행이고, 회원을 지우면 함께 지워진다
        val settings = "INSERT INTO deadline_alarm_settings " +
            "(user_id, week_before, three_days_before, day_before, same_day, alarm_hour, application_start, posting_changed, updated_at) VALUES "
        execute("$settings (1, 0, 1, 1, 0, 9, 1, 1, NOW(6)), (2, 1, 0, 0, 1, 20, 0, 0, NOW(6))")
        assertThatThrownBy { execute("$settings (2, 0, 0, 0, 0, 9, 0, 0, NOW(6))") }
            .isInstanceOf(SQLIntegrityConstraintViolationException::class.java)
        execute("DELETE FROM users WHERE id = 1")
        assertThat(rows("SELECT user_id, alarm_hour FROM deadline_alarm_settings")).containsExactly(listOf<Any?>(2L, 20))

        // 한 회차는 한 번만 끝낸 것으로 적힌다
        val run = "INSERT INTO deadline_alarm_runs (slot_at, finished_at, alarm_count) VALUES ('2026-12-28 09:00:00', NOW(6), 3)"
        execute(run)
        assertThatThrownBy { execute(run) }.isInstanceOf(SQLIntegrityConstraintViolationException::class.java)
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
