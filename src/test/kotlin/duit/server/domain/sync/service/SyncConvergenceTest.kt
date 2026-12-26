package duit.server.domain.sync.service

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate
import kotlin.random.Random

/**
 * 시계가 서로 다른 기기 셋이 아무 때나 고치고, 응답을 잃고, 기다리는 사이에 또 고치고, cursor 까지 잃어도
 * 마지막에 모두 맞추면 같은 근무표를 갖는지 확인한다. [Device] 는 앱이 지킬 규칙(`rules/duty-space.md`)을 그대로 옮긴 것이다
 */
@DisplayName("SyncLedger — 여러 기기가 결국 같아진다")
class SyncConvergenceTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var syncLedger: SyncLedger

    @ParameterizedTest
    @ValueSource(ints = [1, 2, 3, 4, 5, 6, 7, 8])
    fun `아무 순서로 고치고 끊겨도 마지막에는 같아진다`(seed: Int) {
        val random = Random(seed)
        val userId = createUser()
        val devices = listOf(-3 * HOUR, 0L, 2 * HOUR).map { Device(userId, createDevice(userId).deviceId, clockSkew = it) }
        var now = 1_798_300_800_000L

        repeat(120) {
            now += random.nextLong(1, HOUR)
            val device = devices.random(random)
            when (random.nextInt(10)) {
                in 0..4 -> device.edit(random, now)
                in 5..7 -> device.sync(now)
                8 -> device.sync(now, losesResponse = true)
                else -> if (random.nextInt(4) == 0) device.loseCursor() else device.sync(now) { device.edit(random, now) }
            }
        }
        repeat(2) { devices.forEach { it.sync(++now) } }

        val fresh = Device(userId, createDevice(userId).deviceId, clockSkew = 0).apply { sync(++now) }
        assertThat(devices).allSatisfy { assertThat(it.duties()).isEqualTo(fresh.duties()) }
        assertThat(fresh.duties()).isNotEmpty()
    }

    @ParameterizedTest
    @ValueSource(ints = [11, 12, 13])
    fun `모두 맞춘 뒤에 고친 것은 시계와 상관없이 남는다`(seed: Int) {
        val random = Random(seed)
        val userId = createUser()
        val devices = listOf(-3 * HOUR, 0L, 2 * HOUR).map { Device(userId, createDevice(userId).deviceId, clockSkew = it) }
        var now = 1_798_300_800_000L

        repeat(30) {
            now += 100
            devices.forEach { it.sync(now) }
            val device = devices.random(random)
            val (key, typeId) = device.edit(random, now)
            device.sync(now)

            val other = (devices - device).random(random).apply { sync(now) }
            assertThat(other.duties()[key]).isEqualTo(typeId)
        }
    }

    private class Local(val typeId: String?, val changedAt: Long, var sent: Boolean)

    private inner class Device(private val userId: Long, private val deviceId: Long, private val clockSkew: Long) {
        private val rows = HashMap<String, Local>()
        private var cursor: String? = null

        /** 화면에 보이는 근무. 지운 날은 없는 날이다 */
        fun duties(): Map<String, String> = rows.mapNotNull { (key, local) -> local.typeId?.let { key to it } }.toMap()

        fun edit(random: Random, now: Long): Pair<String, String?> {
            val key = LocalDate.of(2026, 12, random.nextInt(1, 7)).toString()
            val typeId = listOf("D", "E", "N", "O", null).random(random)
            // 시계를 뒤로 돌려도 같은 날의 시각은 늘 앞의 것보다 뒤다
            rows[key] = Local(typeId, changedAt = maxOf(now + clockSkew, (rows[key]?.changedAt ?: 0) + 1), sent = false)
            return key to typeId
        }

        fun loseCursor() {
            cursor = null
            sendAllAgain()
        }

        private fun sendAllAgain() = rows.values.forEach { it.sent = false }

        fun sync(now: Long, losesResponse: Boolean = false, whileWaiting: () -> Unit = {}) {
            val sending = rows.filterValues { !it.sent }
            val response = send(sending, now)
            whileWaiting()
            if (losesResponse) return

            if (response.reset && cursor != null) {
                cursor = null
                sendAllAgain()
                return sync(now)
            }
            // 기다리는 사이에 고친 것은 아직 보내지 않은 것이다
            sending.forEach { (key, local) -> if (rows[key] === local) local.sent = true }
            response.changes["dutyDays"].orEmpty()
                .filter { rows[it.key]?.sent != false }
                .forEach { rows[it.key] = Local((it.value as DutyDayDetail?)?.typeId, it.changedAt, sent = true) }
            cursor = response.cursor
            if (response.more) sync(now)
        }

        private fun send(changes: Map<String, Local>, now: Long): SyncResponse {
            if (changes.isEmpty()) return syncLedger.pull(userId, SyncCursor.parseOrNull(cursor))
            val dutyDays = changes.map { (key, local) ->
                val value: JsonNode = objectMapper.valueToTree(local.typeId?.let { DutyDayDetail(typeId = it) })
                SyncChangeRequest(key, local.changedAt, value)
            }
            return syncLedger.exchange(
                userId, deviceId, SyncRequest(cursor, sentAt = now + clockSkew, changes = mapOf("dutyDays" to dutyDays)), now,
            )
        }
    }

    companion object {
        private const val HOUR = 60 * 60 * 1_000L
    }
}
