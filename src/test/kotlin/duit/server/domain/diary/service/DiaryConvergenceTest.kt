package duit.server.domain.diary.service

import duit.server.domain.diary.DiaryApi
import duit.server.domain.diary.DiaryCipher
import duit.server.domain.diary.DiaryPhone
import duit.server.domain.diary.DiaryPhone.Network
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.sql.ResultSet
import kotlin.random.Random

/**
 * 기기 셋이 아무 때나 쓰고 지우고, 요청과 응답을 잃고, 기다리는 사이에 또 써도 쓴 글이 하나도 사라지지 않고 모두 같아지는지 확인한다.
 * [DiaryPhone] 은 앱이 지킬 규칙(`rules/duty-space.md`)을 그대로 옮긴 것이다
 */
@DisplayName("잠근 일지 — 여러 기기에서 써도 쓴 글이 사라지지 않는다")
class DiaryConvergenceTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @ParameterizedTest
    @ValueSource(ints = [1, 2, 3, 4, 5, 6, 7, 8])
    fun `아무 순서로 쓰고 끊겨도 쓴 글이 모두 남고 마지막에는 같아진다`(seed: Int) {
        val owner = Owner(Random(seed))

        repeat(STEPS) { owner.doSomething() }

        owner.assertNothingLost()
    }

    @ParameterizedTest
    @ValueSource(ints = [21, 22, 23, 24, 25, 26])
    fun `서버를 백업에서 되살려도 그 뒤에 쓴 글이 폰에서 다시 올라온다`(seed: Int) {
        val owner = Owner(Random(seed))

        repeat(STEPS / 3) { owner.doSomething() }
        val backup = Backup(owner.userId)
        repeat(STEPS / 3) { owner.doSomething() }
        backup.restore()
        repeat(STEPS / 3) { owner.doSomething() }

        owner.assertNothingLost()
    }

    @Test
    fun `같은 백업에서 두 번 되살려도 첫 번째 뒤에 받은 version 으로 두 번째 뒤의 글을 덮어쓰지 않는다`() {
        val owner = Owner(Random(31))
        val (phone, tablet) = owner.phones
        val id = owner.pageIds.first()
        phone.write(id, listOf("백업 전"))
        listOf(phone, tablet).forEach { it.sync() }
        val backup = Backup(owner.userId)

        backup.restore()
        phone.write(id, phone.linesOf(id) + "첫 번째 뒤 폰에서")
        phone.sync()
        backup.restore()
        tablet.write(id, tablet.linesOf(id) + "두 번째 뒤 태블릿에서")
        tablet.sync()
        phone.write(id, phone.linesOf(id) + "이어서 폰에서")
        repeat(2) { listOf(phone, tablet).forEach { it.sync() } }

        assertThat(phone.linesOf(id)).containsExactlyInAnyOrder("백업 전", "첫 번째 뒤 폰에서", "두 번째 뒤 태블릿에서", "이어서 폰에서")
        assertThat(tablet.linesOf(id)).isEqualTo(phone.linesOf(id))
    }

    /** 한 사람의 기기 셋과, 그 사람이 쓰고 지운 글 */
    private inner class Owner(private val random: Random) {
        val userId = createUser()
        private val vaultId = "vault-${random.nextLong(1_000_000_000L, 9_999_999_999L)}"
        private val cipher = DiaryCipher(vaultId, random.nextBytes(32))
        val pageIds = (1..4).map { cipher.entryId("NURSE", "2026-12-0$it") }
        val phones = listOf(newPhone { turnOn() }, newPhone { open() }, newPhone { open() })

        /** 쓴 줄과 그 줄을 쓴 장. 줄마다 다른 글이다 */
        private val written = LinkedHashMap<String, String>()

        /** 어느 기기에서든 사람이 보고 지운 줄 */
        private val erased = HashSet<String>()

        fun doSomething() {
            val phone = phones.random(random)
            when (random.nextInt(20)) {
                in 0..8 -> write(phone)
                9 -> eraseLine(phone)
                10 -> erasePage(phone)
                in 11..15 -> phone.sync()
                16 -> phone.sync(network = { listOf(Network.OK, Network.LOSES_REQUEST).random(random) })
                in 17..18 -> phone.sync(network = { listOf(Network.OK, Network.LOSES_RESPONSE).random(random) })
                else -> phone.sync(whileWaiting = { if (random.nextInt(3) == 0) write(phone) })
            }
        }

        private fun write(phone: DiaryPhone) {
            val id = pageIds.random(random)
            val line = "${written.size}번째 글"
            written[line] = id
            val lines = phone.linesOf(id)
            val at = random.nextInt(lines.size + 1)
            phone.write(id, lines.take(at) + line + lines.drop(at))
        }

        private fun eraseLine(phone: DiaryPhone) {
            val (id, lines) = phone.diary().entries.randomOrNull(random) ?: return
            val line = lines.random(random)
            erased += line
            phone.write(id, (lines - line).ifEmpty { null })
        }

        private fun erasePage(phone: DiaryPhone) {
            val (id, lines) = phone.diary().entries.randomOrNull(random) ?: return
            erased += lines
            phone.write(id, null)
        }

        fun assertNothingLost() {
            repeat(2) { phones.forEach { it.sync() } }
            val newDevice = newPhone { open() }.apply { sync() }

            val diary = newDevice.diary()
            assertThat(phones).allSatisfy { assertThat(it.diary()).isEqualTo(diary) }
            assertThat(written.filter { (line, id) -> line !in erased && line !in diary[id].orEmpty() }).isEmpty()
            // 겹친 글을 합치는 길을 실제로 지나갔는지
            assertThat(phones.sumOf { it.mergeCount }).isPositive()
        }

        /** 한 번에 두 장씩만 보내, 나눠 보내는 길도 지나가게 한다 */
        private fun newPhone(unlock: DiaryApi.() -> Unit): DiaryPhone {
            val api = DiaryApi(mockMvc, objectMapper, authHeader(userId, createDevice(userId)), vaultId)
            return DiaryPhone(api.apply(unlock), cipher, maxChanges = 2)
        }
    }

    /** 지금 서버에 저장된 일지. 되살리면 그 뒤에 저장한 것이 서버에서 사라진다 */
    private inner class Backup(private val userId: Long) {
        private val revision = jdbcTemplate.queryForObject("SELECT revision FROM diary_vaults WHERE user_id = ?", Long::class.java, userId)
        private val entries: List<Array<Any?>> =
            jdbcTemplate.query("SELECT $COLUMNS FROM diary_entries WHERE user_id = ?", { row, _ -> valuesOf(row) }, userId)

        fun restore() = transactionTemplate.executeWithoutResult {
            jdbcTemplate.update("DELETE FROM diary_entries WHERE user_id = ?", userId)
            jdbcTemplate.batchUpdate("INSERT INTO diary_entries ($COLUMNS) VALUES (?, ?, ?, ?, ?, ?, ?)", entries)
            // 되살린 뒤에 운영에서 하듯 epoch 을 지금 시각으로 바꾼다
            jdbcTemplate.update("UPDATE diary_vaults SET revision = ?, epoch = ? WHERE user_id = ?", revision, System.currentTimeMillis(), userId)
        }

        private fun valuesOf(row: ResultSet): Array<Any?> = arrayOf(
            row.getLong("user_id"), row.getString("entry_id"), row.getInt("version"), row.getLong("revision"),
            row.getBytes("body"), row.getTimestamp("saved_at"), row.getBoolean("deleted"),
        )
    }

    companion object {
        private const val STEPS = 150
        private const val COLUMNS = "user_id, entry_id, version, revision, body, saved_at, deleted"
    }
}
