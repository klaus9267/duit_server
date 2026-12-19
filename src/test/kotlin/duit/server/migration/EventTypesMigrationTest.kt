package duit.server.migration

import duit.server.domain.eventtype.entity.LegacyEventType
import duit.server.support.RequiresDocker
import duit.server.support.fixture.EventTypeFixtures
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.sql.DriverManager
import java.sql.SQLException

/**
 * 운영 스키마(V12, 운영 DB 에서 뜬 DDL)에 운영처럼 유형 11개의 행사·구독을 넣고 V13 부터 V18 까지 올린다
 */
@RequiresDocker
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("V18 행사 유형 테이블 마이그레이션 (MySQL)")
class EventTypesMigrationTest {

    @BeforeAll
    fun migrateFromProductionSchema() {
        val legacyCodes = LegacyEventType.entries.map { it.name }
        execute(
            "INSERT INTO users (id, auto_add_bookmark_to_calendar, nickname) VALUES (1, b'0', '구독자')",
            "INSERT INTO events (id, title, status, status_group, event_type) VALUES " +
                legacyCodes.mapIndexed { index, code -> "(${index + 1}, '행사$index', 'ACTIVE', 'ACTIVE', '$code')" }.joinToString(),
            "INSERT INTO subscriptions (id, user_id, type, event_type, created_at) VALUES " +
                "(1, 1, 'EVENT_TYPE', 'SEMINAR', NOW(6)), (2, 1, 'EVENT_TYPE', 'SUPPORTERS', NOW(6))",
            "INSERT INTO subscriptions (id, user_id, type, keyword, created_at) VALUES (3, 1, 'EVENT_KEYWORD', '간호', NOW(6))",
        )

        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("12")
            .target("18")
            .load()
            .migrate()
    }

    @Test
    fun `기본 유형 11개가 단위 테스트 픽스처와 같은 이름·순서·대체 유형으로 들어간다`() {
        val seeded = rows("SELECT code, name, display_order, legacy_code, description FROM event_types ORDER BY display_order")

        assertThat(seeded.map { listOf(it[0], it[1], it[2], it[3]) }).containsExactlyElementsOf(
            EventTypeFixtures.builtIns().map { listOf(it.code, it.name, it.displayOrder, it.legacyCode) },
        )
        assertThat(seeded.map { it[4] as String }).allSatisfy { assertThat(it).isNotBlank().hasSizeLessThanOrEqualTo(300) }
    }

    @Test
    fun `있던 행사·구독의 유형은 그대로이고 컬럼은 VARCHAR(30) 이다`() {
        assertThat(rows("SELECT event_type FROM events ORDER BY id").map { it[0] })
            .containsExactlyElementsOf(LegacyEventType.entries.map { it.name })
        assertThat(rows("SELECT id, event_type FROM subscriptions ORDER BY id"))
            .containsExactly(listOf(1L, "SEMINAR"), listOf(2L, "SUPPORTERS"), listOf(3L, null))
        assertThat(rows(COLUMN_TYPES)).containsExactly(
            listOf("events", "varchar(30)", "NO", "utf8mb4_0900_ai_ci"),
            listOf("subscriptions", "varchar(30)", "YES", "utf8mb4_0900_ai_ci"),
        )
    }

    @Test
    fun `행사·구독은 없는 유형을 가리킬 수 없고, 쓰이는 유형은 지울 수 없다`() {
        assertForeignKeyViolation { execute("INSERT INTO events (title, status, event_type) VALUES ('없는 유형', 'ACTIVE', 'NOPE')") }
        assertForeignKeyViolation {
            execute("INSERT INTO subscriptions (user_id, type, event_type, created_at) VALUES (1, 'EVENT_TYPE', 'NOPE', NOW(6))")
        }
        assertForeignKeyViolation { execute("DELETE FROM event_types WHERE code = 'SEMINAR'") }
        assertThat(rows("SELECT COUNT(*) FROM event_types")).containsExactly(listOf(11L))
    }

    @Test
    fun `행사 유형은 비울 수 없다 (옛 서버도 늘 채운다)`() {
        assertThatThrownBy { execute("INSERT INTO events (title, status) VALUES ('유형 없음', 'ACTIVE')") }
            .isInstanceOf(SQLException::class.java)
    }

    @Test
    fun `새 유형을 만들어 쓰고, 행사가 없어지면 지울 수 있다`() {
        execute(
            "INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at) " +
                "VALUES ('INTERNSHIP', '인턴십·수련', '설명', 105, 'TRAINING', NOW(6), NOW(6))",
            "INSERT INTO events (id, title, status, event_type) VALUES (100, '인턴십 행사', 'ACTIVE', 'INTERNSHIP')",
        )
        assertForeignKeyViolation { execute("DELETE FROM event_types WHERE code = 'INTERNSHIP'") }

        execute("DELETE FROM events WHERE id = 100", "DELETE FROM event_types WHERE code = 'INTERNSHIP'")

        assertThat(rows("SELECT COUNT(*) FROM event_types WHERE code = 'INTERNSHIP'")).containsExactly(listOf(0L))
    }

    @Test
    fun `대체 유형은 기본 유형만, 이름은 겹치지 않게 DB 도 막는다`() {
        assertThatThrownBy {
            execute(
                "INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at) " +
                    "VALUES ('MENTORING', '멘토링', '설명', 106, 'INTERNSHIP', NOW(6), NOW(6))",
            )
        }.isInstanceOf(SQLException::class.java).hasMessageContaining("ck_event_types_legacy_code")
        assertThatThrownBy {
            execute(
                "INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at) " +
                    "VALUES ('SEMINAR2', '세미나', '설명', 107, 'SEMINAR', NOW(6), NOW(6))",
            )
        }.isInstanceOf(SQLException::class.java).hasMessageContaining("uk_event_types_name")
    }

    @Test
    fun `유형 필터와 유형별 행사 수를 외래키 인덱스로 찾는다`() {
        assertThat(rows(EVENT_TYPE_INDEXES).map { it[0] }).containsExactly("fk_events_event_type")
    }

    private fun assertForeignKeyViolation(action: () -> Unit) {
        assertThatThrownBy(action).isInstanceOf(SQLException::class.java).hasMessageContaining("foreign key constraint")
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
        val mysql: MySQLContainer<*> = MySQLContainer("mysql:8.0").withInitScript("db/baseline/mysql-schema-v12.sql")

        private const val COLUMN_TYPES = """
            SELECT TABLE_NAME, COLUMN_TYPE, IS_NULLABLE, COLLATION_NAME FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('events', 'subscriptions') AND COLUMN_NAME = 'event_type'
            ORDER BY TABLE_NAME
        """

        private const val EVENT_TYPE_INDEXES = """
            SELECT INDEX_NAME FROM information_schema.STATISTICS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'events' AND COLUMN_NAME = 'event_type'
        """
    }
}
