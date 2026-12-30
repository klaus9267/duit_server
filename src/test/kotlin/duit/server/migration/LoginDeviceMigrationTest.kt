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
class LoginDeviceMigrationTest {

    @Test
    fun `V25 는 기기 테이블을 만들고, 이미 등록된 푸시 토큰과 이전 버전 서버의 insert 를 그대로 둔다`() {
        execute(
            "CREATE TABLE users (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, nickname VARCHAR(255) NOT NULL)",
            "CREATE TABLE user_device_tokens (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, " +
                "token VARCHAR(512) NOT NULL UNIQUE, FOREIGN KEY (user_id) REFERENCES users (id))",
            "INSERT INTO users (id, nickname) VALUES (1, 'a'), (2, 'b')",
            "INSERT INTO user_device_tokens (user_id, token) VALUES (1, 'before')",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("24")
            .target("25")
            .load()
            .migrate()

        execute(
            "INSERT INTO user_device_tokens (user_id, token) VALUES (1, 'old-server')",
            insertDevice(id = 1, userId = 1, key = "key-a"),
            insertDevice(id = 2, userId = 2, key = "key-a"),
            "INSERT INTO user_device_tokens (user_id, token, login_device_id) VALUES (1, 'linked', 1)",
        )
        assertThat(count("SELECT COUNT(*) FROM user_device_tokens WHERE login_device_id IS NULL")).isEqualTo(2)
        assertThatThrownBy { execute(insertDevice(id = 3, userId = 1, key = "key-a")) }
            .isInstanceOf(SQLException::class.java).hasMessageContaining("Duplicate")

        // 기기를 지우면 푸시 토큰은 기기만 비우고 남는다. 회원을 지우면 그 회원의 기기도 지워진다
        execute("DELETE FROM login_devices WHERE id = 1")
        assertThat(count("SELECT COUNT(*) FROM user_device_tokens WHERE token = 'linked' AND login_device_id IS NULL")).isEqualTo(1)
        execute("DELETE FROM users WHERE id = 2")
        assertThat(count("SELECT COUNT(*) FROM login_devices")).isZero()
    }

    private fun insertDevice(id: Long, userId: Long, key: String) =
        "INSERT INTO login_devices (id, user_id, device_key, name, platform, session_no, signed_in, auth_time, opened_at, created_at, updated_at) " +
            "VALUES ($id, $userId, '$key', 'iPhone', 'IPHONE', 1, b'1', 0, NOW(6), NOW(6), NOW(6))"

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
