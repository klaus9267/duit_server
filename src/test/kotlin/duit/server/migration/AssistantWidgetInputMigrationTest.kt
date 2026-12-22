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
class AssistantWidgetInputMigrationTest {

    @Test
    fun `V22 는 위젯 입력 테이블과 질문의 위젯 입력 글을 더하고, 회원이나 차례를 지우면 그 입력도 지워진다`() {
        execute("CREATE TABLE users (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, nickname VARCHAR(255) NOT NULL)")
        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("20")
            .target("21")
            .load()
            .migrate()
        // V21 로 저장된 차례가 V22 뒤에도 그대로다 (blue-green 중 이전 서버가 쓴 행)
        execute(
            "INSERT INTO users (id, nickname) VALUES (1, 'a'), (2, 'b')",
            "INSERT INTO assistant_turns (id, user_id, client_message_id, user_text, status, created_at) VALUES (10, 1, 'm-1', '퀴즈 내줘', 'COMPLETED', NOW(6))",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .target("22")
            .load()
            .migrate()

        assertThat(count("SELECT COUNT(*) FROM assistant_turns WHERE id = 10 AND widget_note IS NULL")).isEqualTo(1)
        execute(
            "INSERT INTO assistant_turns (id, user_id, client_message_id, user_text, status, widget_note, created_at) " +
                "VALUES (20, 2, 'm-1', '틀린 거 설명해 줘', 'COMPLETED', CONCAT('[위젯 입력] 🧪 ', REPEAT('가', 3000)), NOW(6))",
            "INSERT INTO assistant_widget_inputs (user_id, turn_id, widget_id, inputs_json, created_at, updated_at) " +
                "VALUES (1, 10, 'w_quiz', CONCAT('{\"state\":{\"memo\":\"', REPEAT('가', 10000), '\"}}'), NOW(6), NOW(6))",
            "INSERT INTO assistant_widget_inputs (user_id, turn_id, widget_id, inputs_json, created_at, updated_at) " +
                "VALUES (2, 20, 'w_calc', '{}', NOW(6), NOW(6))",
        )
        assertThat(count("SELECT revision FROM assistant_widget_inputs WHERE widget_id = 'w_quiz'")).isEqualTo(1)
        assertThat(count("SELECT reported_revision FROM assistant_widget_inputs WHERE widget_id = 'w_quiz'")).isEqualTo(0)
        assertThat(count("SELECT CHAR_LENGTH(widget_note) FROM assistant_turns WHERE id = 20")).isEqualTo(3010)

        // 한 차례의 같은 위젯은 한 행
        assertThatThrownBy {
            execute(
                "INSERT INTO assistant_widget_inputs (user_id, turn_id, widget_id, inputs_json, created_at, updated_at) " +
                    "VALUES (1, 10, 'w_quiz', '{}', NOW(6), NOW(6))"
            )
        }.isInstanceOf(SQLException::class.java).hasMessageContaining("Duplicate")

        execute("DELETE FROM users WHERE id = 1", "DELETE FROM assistant_turns WHERE id = 20")
        assertThat(count("SELECT COUNT(*) FROM assistant_widget_inputs")).isEqualTo(0)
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
