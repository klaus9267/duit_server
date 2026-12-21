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
class AssistantMigrationTest {

    @Test
    fun `V21 은 AI 비서 테이블을 만들고, 회원을 지우면 그 회원의 대화·기억·사용량·버튼도 지워진다`() {
        execute("CREATE TABLE users (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, nickname VARCHAR(255) NOT NULL)")

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("20")
            .target("21")
            .load()
            .migrate()

        assertThat(count("SELECT COUNT(*) FROM assistant_controls WHERE name = 'global' AND paused = b'0'")).isEqualTo(1)

        execute(
            "INSERT INTO users (id, nickname) VALUES (1, 'a'), (2, 'b')",
            *listOf(1, 2).flatMap { id ->
                listOf(
                    "INSERT INTO assistant_threads (user_id, created_at, updated_at) VALUES ($id, NOW(6), NOW(6))",
                    "INSERT INTO assistant_turns (user_id, client_message_id, user_text, status, messages_json, created_at) " +
                        "VALUES ($id, 'm-1', '서울 대학병원 채용 찾아줘 🏥', 'COMPLETED', REPEAT('가', 70000), NOW(6))",
                    "INSERT INTO assistant_memories (user_id, category, content, source, created_at, updated_at) " +
                        "VALUES ($id, 'PROFILE', '간호학과 4학년', 'USER', NOW(6), NOW(6))",
                    "INSERT INTO assistant_daily_usages (user_id, usage_date, message_count) VALUES ($id, CURDATE(), 1)",
                    "INSERT INTO assistant_actions (id, user_id, type, target, label, status, expires_at, created_at) " +
                        "VALUES ('act-$id', $id, 'BOOKMARK_ADD', 'job:1', '북마크', 'PENDING', NOW(6), NOW(6))",
                )
            }.toTypedArray(),
            "DELETE FROM users WHERE id = 1",
        )

        listOf("assistant_threads", "assistant_turns", "assistant_memories", "assistant_daily_usages", "assistant_actions").forEach { table ->
            assertThat(count("SELECT COUNT(*) FROM $table")).describedAs(table).isEqualTo(1)
            assertThat(count("SELECT COUNT(*) FROM $table WHERE user_id = 2")).describedAs(table).isEqualTo(1)
        }
        // 이모지(4바이트)와 64KB 를 넘는 모델 메시지를 그대로 담는다
        assertThat(count("SELECT CHAR_LENGTH(messages_json) FROM assistant_turns WHERE user_id = 2")).isEqualTo(70_000)
        assertThat(count("SELECT COUNT(*) FROM assistant_turns WHERE user_text LIKE '%🏥%'")).isEqualTo(1)

        // 같은 사용자의 같은 클라이언트 메시지 ID 는 한 차례만, 대화는 사용자당 하나
        assertThatThrownBy {
            execute(
                "INSERT INTO assistant_turns (user_id, client_message_id, user_text, status, created_at) " +
                    "VALUES (2, 'm-1', '다시', 'RUNNING', NOW(6))"
            )
        }.isInstanceOf(SQLException::class.java).hasMessageContaining("Duplicate")
        assertThatThrownBy { execute("INSERT INTO assistant_threads (user_id, created_at, updated_at) VALUES (2, NOW(6), NOW(6))") }
            .isInstanceOf(SQLException::class.java).hasMessageContaining("Duplicate")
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
