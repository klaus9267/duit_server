package duit.server.domain.sync.service

import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.service.DefaultDutyTypes
import duit.server.domain.duty.service.RosterCalendar
import duit.server.domain.duty.service.RosterDuty
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncChangeResponse
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.YearMonth
import kotlin.random.Random

/**
 * 시계가 서로 다른 기기 셋이 아무 때나 고치고, 응답을 잃고, 기다리는 사이에 또 고치고, cursor 까지 잃고,
 * 그사이 병동 근무표가 다시 올라와도 마지막에 모두 맞추면 같은 근무표를 갖는지 확인한다.
 * [Device] 는 앱이 지킬 규칙(`rules/duty-space.md`)을 그대로 옮긴 것이다
 */
@DisplayName("SyncLedger — 여러 기기가 결국 같아진다")
class SyncConvergenceTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var syncLedger: SyncLedger

    @Autowired
    private lateinit var rosterCalendar: RosterCalendar

    @ParameterizedTest
    @ValueSource(ints = [1, 2, 3, 4, 5, 6, 7, 8])
    fun `아무 순서로 고치고 끊겨도 마지막에는 같아진다`(seed: Int) {
        val random = Random(seed)
        val userId = createUser()
        val devices = listOf(-3 * HOUR, 0L, 2 * HOUR).map { Device(userId, createDevice(userId).deviceId, clockSkew = it) }
        var now = START

        repeat(150) {
            now += random.nextLong(1, HOUR)
            val device = devices.random(random)
            when (random.nextInt(12)) {
                in 0..4 -> device.editAnything(random, now)
                in 5..7 -> device.sync(now)
                8 -> device.sync(now, losesResponse = true)
                9 -> if (random.nextInt(4) == 0) device.sendAllAgain() else device.sync(now) { device.editAnything(random, now) }
                else -> uploadRoster(userId, dates.map { typeIds.random(random) })
            }
        }
        repeat(2) { devices.forEach { it.sync(++now) } }

        val fresh = Device(userId, createDevice(userId).deviceId, clockSkew = 0).apply { sync(++now) }
        assertThat(devices).allSatisfy { assertThat(it.days()).isEqualTo(fresh.days()) }
        assertThat(fresh.days()).isNotEmpty()
    }

    @ParameterizedTest
    @ValueSource(ints = [11, 12, 13])
    fun `모두 맞춘 뒤에 고친 것은 시계와 상관없이 남는다`(seed: Int) {
        val random = Random(seed)
        val userId = createUser()
        val devices = listOf(-3 * HOUR, 0L, 2 * HOUR).map { Device(userId, createDevice(userId).deviceId, clockSkew = it) }
        var now = START

        repeat(30) {
            now += 100
            devices.forEach { it.sync(now) }
            val device = devices.random(random)
            val date = device.editAnything(random, now)
            device.sync(now)

            val other = (devices - device).random(random).apply { sync(now) }
            assertThat(other.days()[date]).isEqualTo(device.days()[date])
        }
    }

    @ParameterizedTest
    @ValueSource(ints = [21, 22, 23, 24, 25, 26])
    fun `근무표가 다시 올라오는 동안 폰에서 적은 것은 언제 보내도 남고, 근무는 마지막 근무표를 따른다`(seed: Int) {
        val random = Random(seed)
        val userId = createUser()
        val phone = Device(userId, createDevice(userId).deviceId, clockSkew = 0)
        val written = HashMap<String, Int>()
        var roster = emptyList<String?>()
        var now = START

        fun writeOvertime() = dates.random(random).let { date ->
            written[date] = random.nextInt(1, 600)
            phone.edit(date, "overtimeMinutes", now) { it.copy(overtimeMinutes = written[date]) }
        }

        repeat(120) {
            now += random.nextLong(1, HOUR)
            when (random.nextInt(10)) {
                in 0..3 -> writeOvertime()
                in 4..5 -> {
                    roster = dates.map { typeIds.filterNotNull().random(random) }
                    uploadRoster(userId, roster)
                }
                in 6..7 -> phone.sync(now, losesResponse = random.nextBoolean())
                8 -> phone.sync(now) { writeOvertime() }
                else -> phone.receiveAllAgain()
            }
        }
        repeat(2) { phone.sync(++now) }

        assertThat(phone.days()).isEqualTo(
            dates.zip(roster) { date, typeId -> date to DutyDayDetail(typeId = typeId, overtimeMinutes = written[date]) }.toMap()
        )
    }

    /** 병동 근무표를 올려 [dates] 의 근무를 바꾼다. null 은 근무표에서 비어 있는 날이다 */
    private fun uploadRoster(userId: Long, typeIds: List<String?>) = syncLedger.edit(userId) { edit ->
        rosterCalendar.follow(edit, MONTH, typeIds.map { typeId -> typeId?.let { RosterDuty(it, DefaultDutyTypes[it]!!, WARD_ID) } }, setOf(WARD_ID))
    }

    /** 폰에 있는 하루. [value] 가 null 이면 지운 날이다. [unsent] 는 고치고 아직 보내지 않은 칸이다 */
    private data class Local(val value: DutyDayDetail?, val changedAt: Long, val unsent: Set<String>)

    private inner class Device(private val userId: Long, private val deviceId: Long, private val clockSkew: Long) {
        private val rows = HashMap<String, Local>()
        private var cursor: String? = null

        /** 화면에 보이는 근무. 지운 날은 없는 날이다 */
        fun days(): Map<String, DutyDayDetail> = rows.mapNotNull { (key, local) -> local.value?.let { key to it } }.toMap()

        fun editAnything(random: Random, now: Long): String = dates.random(random).also { date ->
            when (random.nextInt(5)) {
                0 -> edit(date, field = null, now) { null }
                1 -> edit(date, "overtimeMinutes", now) { it.copy(overtimeMinutes = random.nextInt(0, 600)) }
                2 -> edit(date, "wishedOff", now) { it.copy(wishedOff = !it.wishedOff) }
                else -> edit(date, "typeId", now) { it.copy(typeId = typeIds.random(random)) }
            }
        }

        /** @param field 고치는 칸. 지우는 것이면 null */
        fun edit(date: String, field: String?, now: Long, change: (DutyDayDetail) -> DutyDayDetail?) {
            val before = rows[date]
            val value = change(before?.value ?: DutyDayDetail())
            val fields = field?.let(::setOf) ?: allFields
            // 시계를 뒤로 돌려도 같은 날의 시각은 늘 앞의 것보다 뒤다
            rows[date] = Local(value, maxOf(now + clockSkew, (before?.changedAt ?: 0) + 1), before?.unsent.orEmpty() + fields)
        }

        /** 서버가 백업에서 되살아나 cursor 를 모른다 */
        fun sendAllAgain() {
            cursor = null
            rows.replaceAll { _, local -> local.copy(unsent = allFields) }
        }

        /** 새 종류를 다루게 된 앱은 cursor 만 지운다 */
        fun receiveAllAgain() {
            cursor = null
        }

        fun sync(now: Long, losesResponse: Boolean = false, whileWaiting: () -> Unit = {}) {
            val sending = rows.filterValues { it.unsent.isNotEmpty() }
            val response = send(sending, now)
            // 기다리는 사이에 고친 칸만 표시가 남게 한다
            sending.forEach { (key, local) -> rows[key] = local.copy(unsent = emptySet()) }
            whileWaiting()
            if (losesResponse) {
                sending.forEach { (key, local) -> rows.computeIfPresent(key) { _, row -> row.copy(unsent = row.unsent + local.unsent) } }
                return
            }
            if (response.reset && cursor != null) {
                sendAllAgain()
                return sync(now)
            }
            response.changes["dutyDays"].orEmpty().forEach(::receive)
            cursor = response.cursor
            if (response.more) sync(now)
        }

        private fun receive(change: SyncChangeResponse) {
            val received = change.value as DutyDayDetail?
            val mine = rows[change.key]
            rows[change.key] = when {
                mine == null || mine.unsent.isEmpty() -> Local(received, change.changedAt, unsent = emptySet())
                // 내가 지웠거나 다른 기기가 지웠으면 폰의 것을 통째로 둔다
                mine.value == null || received == null -> mine
                // 아직 보내지 않은 칸만 폰의 것을 남긴다
                else -> mine.copy(value = objectMapper.treeToValue(
                    tree(received).setAll<ObjectNode>(tree(mine.value).retain(mine.unsent)), DutyDayDetail::class.java,
                ))
            }
        }

        private fun send(sending: Map<String, Local>, now: Long): SyncResponse {
            if (sending.isEmpty()) return syncLedger.pull(userId, SyncCursor.parseOrNull(cursor))
            val dutyDays = sending.map { (key, local) ->
                SyncChangeRequest(key, local.changedAt, objectMapper.valueToTree(local.value), local.unsent)
            }
            return syncLedger.exchange(
                userId, deviceId, SyncRequest(cursor, sentAt = now + clockSkew, changes = mapOf("dutyDays" to dutyDays)), now,
            )
        }

        private fun tree(value: DutyDayDetail): ObjectNode = objectMapper.valueToTree(value)
    }

    private companion object {
        const val HOUR = 60 * 60 * 1_000L
        const val START = 1_798_300_800_000L
        const val WARD_ID = 1L
        val MONTH: YearMonth = YearMonth.of(2026, 12)
        val dates = (1..6).map { MONTH.atDay(it).toString() }
        val typeIds = listOf("D", "E", "N", "O", null)
        val allFields = setOf("typeId", "overtimeMinutes", "mealSkipped", "wishedOff", "callOuts")
    }
}
