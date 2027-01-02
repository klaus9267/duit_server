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
class WardOptOutMigrationTest {

    @Test
    fun `V41 은 들어오지 않은 사람의 줄에서만 무슨 휴가인지 지운다`() {
        migrateTo("40")
        val types = """{"sickLong":{"kind":"LEAVE","leaveQuarters":0},"SK":{"kind":"DAY","leaveQuarters":0},"offClinic":{"kind":"OFF","leaveQuarters":0},""" +
            """"quarter":{"kind":"LEAVE","leaveQuarters":1},"V":{"kind":"LEAVE","leaveQuarters":4},"hf":{"kind":"LEAVE","leaveQuarters":2}}"""
        val duties = "D,sk,V,,sl,hf,em,O,sickLong,SK,offClinic,quarter,X,"
        execute(
            "SET FOREIGN_KEY_CHECKS = 0",
            "INSERT INTO wards (id, hospital, name, approval_required, open_upload, invite_code, invite_token, invite_expires_at, created_at) " +
                "VALUES (1, '병원', '병동', 0, 1, 'ABC234', 'token', NOW(6), NOW(6))",
            "INSERT INTO ward_people (id, ward_id, masked_name, name_hash, member_id) VALUES (1, 1, '임○아', 'a', NULL), (2, 1, '김○린', 'b', 7), (3, 1, '최○진', 'c', NULL)",
            "INSERT INTO ward_rosters (id, ward_id, month_start, types, uploaded_at) VALUES (1, 1, '2027-01-01', '$types', NOW(6)), (2, 1, '2027-02-01', '{}', NOW(6))",
            "INSERT INTO ward_roster_rows (id, roster_id, person_id, duties) VALUES " +
                "(1, 1, 1, '$duties'), (2, 1, 2, '$duties'), (3, 2, 1, 'sk,V,hf,D'), (4, 2, 3, ''), (5, 2, 2, 'sk')",
        )

        migrateTo("41")

        assertThat(duties()).containsExactly(
            "D,~leave,~leave,,~leave,hf,em,O,~leave,SK,O,quarter,X,",
            duties,
            "~leave,~leave,hf,D",
            "",
            "sk",
        )
    }

    private fun migrateTo(version: String) {
        Flyway.configure()
            .dataSource(mysql.jdbcUrl, mysql.username, mysql.password)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("12")
            .target(version)
            .load()
            .migrate()
    }

    private fun execute(vararg sqls: String) = connection().use { connection ->
        connection.createStatement().use { statement -> sqls.forEach(statement::execute) }
    }

    private fun duties(): List<String> = connection().use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery("SELECT duties FROM ward_roster_rows ORDER BY id").use { rows ->
                generateSequence { if (rows.next()) rows.getString(1) else null }.toList()
            }
        }
    }

    private fun connection() = DriverManager.getConnection(mysql.jdbcUrl, mysql.username, mysql.password)

    companion object {
        @Container
        @JvmStatic
        val mysql: MySQLContainer<*> = MySQLContainer("mysql:8.0").withInitScript("db/baseline/mysql-schema-v12.sql")
    }
}
