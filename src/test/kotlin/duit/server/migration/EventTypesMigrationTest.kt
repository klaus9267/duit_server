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
import org.springframework.core.io.FileSystemResource
import org.springframework.core.io.support.EncodedResource
import org.springframework.jdbc.datasource.init.ScriptUtils
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.sql.DriverManager
import java.sql.SQLException

/**
 * 운영 스키마(V12, 운영 DB 에서 뜬 DDL)에 운영처럼 유형 11개의 행사·구독을 넣고 V13 부터 마지막 마이그레이션까지 올린다
 * (V18 표와 기본 유형, V19 행사 외래키, V20 구독 외래키·legacy_match).
 * 이전 이미지로 되돌릴 때 쓰는 scripts/sql 의 스크립트도 여기서 돌려 본다. 마지막 스키마에서 돌리므로
 * 뒤의 마이그레이션이 구독 컬럼을 바꿔 스크립트의 컬럼 목록이 어긋나면 이 테스트가 실패한다
 */
@RequiresDocker
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("V18~V20 행사 유형 테이블 마이그레이션 (MySQL)")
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
        assertThat(rows("SELECT id, event_type, IF(legacy_match, 'Y', 'N') FROM subscriptions WHERE id <= 3 ORDER BY id"))
            .containsExactly(listOf(1L, "SEMINAR", "Y"), listOf(2L, "SUPPORTERS", "Y"), listOf(3L, null, "Y"))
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
    fun `표를 만드는 단계와 두 외래키 단계가 따로 기록된다 (실패한 단계만 다시 돌린다)`() {
        assertThat(rows("SELECT version, success FROM flyway_schema_history WHERE version IN ('18', '19', '20') ORDER BY installed_rank"))
            .containsExactly(listOf("18", true), listOf("19", true), listOf("20", true))
    }

    @Test
    fun `이전 이미지로 되돌릴 때 새 유형의 행사·구독을 옮겨 두고, 다시 올린 뒤 원래대로 돌린다`() {
        // 관리자가 행사 없는 기본 유형 셋(워크숍·공모전·웨비나)을 지우고, 새 유형 둘을 만들었다. 하나는 지운 워크숍의 이름을 쓴다
        val emptiedBuiltIns = rows("SELECT id, event_type FROM events WHERE event_type IN ('WORKSHOP', 'CONTEST', 'WEBINAR')")
        execute(
            "CREATE TABLE event_types_before_rollback_test AS SELECT * FROM event_types WHERE code IN ('WORKSHOP', 'CONTEST', 'WEBINAR')",
            "UPDATE events SET event_type = 'ETC' WHERE event_type IN ('WORKSHOP', 'CONTEST', 'WEBINAR')",
            "DELETE FROM event_types WHERE code IN ('WORKSHOP', 'CONTEST', 'WEBINAR')",
            "INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at) VALUES " +
                "('MENTORSHIP', '멘토십', '설명', 108, 'TRAINING', NOW(6), NOW(6)), ('HANDS_ON', '워크숍', '설명', 109, 'ETC', NOW(6), NOW(6))",
            "INSERT INTO events (id, title, status, event_type) VALUES (200, '멘토십 행사', 'ACTIVE', 'MENTORSHIP'), (201, '멘토십 행사2', 'ACTIVE', 'MENTORSHIP')",
            "INSERT INTO subscriptions (id, user_id, type, event_type, legacy_match, created_at) VALUES (200, 1, 'EVENT_TYPE', 'MENTORSHIP', b'0', NOW(6))",
        )
        try {
            runScript("scripts/sql/rollback_dynamic_event_types.sql")

            assertThat(rows("SELECT id, event_type FROM events WHERE id IN (200, 201) ORDER BY id"))
                .containsExactly(listOf(200L, "TRAINING"), listOf(201L, "TRAINING"))
            assertThat(rows("SELECT COUNT(*) FROM subscriptions WHERE id = 200")).containsExactly(listOf(0L))
            // 지운 기본 유형을 다시 넣었다. 이름이 겹치는 워크숍은 '_코드' 로
            assertThat(rows("SELECT code, name FROM event_types WHERE code IN ('WORKSHOP', 'CONTEST', 'WEBINAR') ORDER BY code"))
                .containsExactly(listOf("CONTEST", "공모전"), listOf("WEBINAR", "웨비나"), listOf("WORKSHOP", "_WORKSHOP"))
            // 이전 이미지(enum)가 아는 값만 남았다
            assertThat(rows(USED_TYPES).map { it[0] }).allSatisfy { assertThat(it).isIn(LegacyEventType.entries.map(LegacyEventType::name)) }

            // 전환 전까지 새 이미지가 새 유형 행사를 하나 더 받았다. 전환 직후 한 번 더 돌린다
            execute("INSERT INTO events (id, title, status, event_type) VALUES (203, '멘토십 행사3', 'ACTIVE', 'MENTORSHIP')")
            runScript("scripts/sql/rollback_dynamic_event_types.sql")
            assertThat(rows("SELECT event_type FROM events WHERE id = 203")).containsExactly(listOf("TRAINING"))

            // 이전 이미지가 다시 넣은 워크숍으로 행사를 만들었고(외래키 통과), 관리자가 201 의 유형을 바꿨다.
            // 새 이미지를 다시 올린 뒤 관리자가 다시 넣은 공모전을 대체 유형으로 쓰는 유형을 만들었다
            execute(
                "INSERT INTO events (id, title, status, event_type) VALUES (202, '워크숍 행사', 'ACTIVE', 'WORKSHOP')",
                "UPDATE events SET event_type = 'SEMINAR' WHERE id = 201",
                "INSERT INTO event_types (code, name, description, display_order, legacy_code, created_at, updated_at) VALUES " +
                    "('PITCH', '피칭 대회', '설명', 107, 'CONTEST', NOW(6), NOW(6))",
            )

            runScript("scripts/sql/restore_dynamic_event_types.sql")

            assertThat(rows("SELECT id, event_type FROM events WHERE id IN (200, 201, 202, 203) ORDER BY id")).containsExactly(
                listOf(200L, "MENTORSHIP"),
                listOf(201L, "SEMINAR"),
                listOf(202L, "WORKSHOP"),
                listOf(203L, "MENTORSHIP"),
            )
            assertThat(rows("SELECT event_type, IF(legacy_match, 'Y', 'N') FROM subscriptions WHERE id = 200"))
                .containsExactly(listOf("MENTORSHIP", "N"))
            // 쓰이지 않은 웨비나는 다시 지우고, 행사가 생긴 워크숍과 다른 유형의 대체 유형인 공모전은 남긴다
            assertThat(rows("SELECT code FROM event_types WHERE code IN ('WORKSHOP', 'CONTEST', 'WEBINAR') ORDER BY code"))
                .containsExactly(listOf("CONTEST"), listOf("WORKSHOP"))

            runScript("scripts/sql/cleanup_dynamic_event_types_rollback.sql")
            assertThat(rows(ROLLBACK_TABLES)).containsExactly(listOf(0L))
        } finally {
            execute(
                "DELETE FROM subscriptions WHERE id = 200",
                "DELETE FROM events WHERE id IN (200, 201, 202, 203)",
                "DELETE FROM event_types WHERE code IN ('MENTORSHIP', 'HANDS_ON', 'PITCH', 'WORKSHOP', 'CONTEST', 'WEBINAR')",
                "INSERT INTO event_types SELECT * FROM event_types_before_rollback_test",
                "DROP TABLE event_types_before_rollback_test",
                "DROP TABLE IF EXISTS event_type_rollback_events",
                "DROP TABLE IF EXISTS event_type_rollback_subscriptions",
                "DROP TABLE IF EXISTS event_type_rollback_reinserted_types",
            )
            emptiedBuiltIns.forEach { (id, type) -> execute("UPDATE events SET event_type = '$type' WHERE id = $id") }
        }
    }

    @Test
    fun `유형 필터와 유형별 행사 수를 외래키 인덱스로 찾는다`() {
        assertThat(rows(EVENT_TYPE_INDEXES).map { it[0] }).containsExactly("fk_events_event_type")
    }

    private fun assertForeignKeyViolation(action: () -> Unit) {
        assertThatThrownBy(action).isInstanceOf(SQLException::class.java).hasMessageContaining("foreign key constraint")
    }

    private fun runScript(path: String) {
        connection().use { connection -> ScriptUtils.executeSqlScript(connection, EncodedResource(FileSystemResource(path), Charsets.UTF_8)) }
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

        private const val USED_TYPES = """
            SELECT DISTINCT event_type FROM events
            UNION SELECT DISTINCT event_type FROM subscriptions WHERE event_type IS NOT NULL
        """

        private const val ROLLBACK_TABLES = """
            SELECT COUNT(*) FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME LIKE 'event\\_type\\_rollback\\_%'
        """
    }
}
