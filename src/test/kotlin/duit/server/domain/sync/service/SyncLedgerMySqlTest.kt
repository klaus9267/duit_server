package duit.server.domain.sync.service

import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncSide
import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.repository.SyncStateRepository
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDate

@DisplayName("SyncLedger (MySQL) — 동시 요청")
class SyncLedgerMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var syncLedger: SyncLedger

    @Autowired
    private lateinit var syncStateRepository: SyncStateRepository

    private val now = System.currentTimeMillis()

    @Test
    fun `여러 기기의 첫 요청이 겹쳐도 하나씩 적고 아무것도 잃지 않는다`() {
        val userId = createUser()
        val devices = List(6) { createDevice(userId).deviceId }
        val dates = devices.indices.map { LocalDate.of(2026, 12, 1).plusDays(it.toLong()).toString() }

        concurrently(devices.size) { push(userId, devices[it], "dutyDays", dates[it] to DutyDayDetail("D")) }.forEach { it.getOrThrow() }

        assertThat(syncStateRepository.findById(userId).get().revision).isEqualTo(6)
        assertThat(syncLedger.pull(userId, null).changes.getValue("dutyDays").map { it.key }).containsExactlyInAnyOrderElementsOf(dates)
    }

    @Test
    fun `같은 날을 한꺼번에 바꾸면 도착한 순서와 상관없이 나중에 바꾼 값이 남고, 진 쪽과 이긴 쪽이 모두 안다`() {
        repeat(3) {
            val userId = createUser()
            val devices = List(6) { createDevice(userId).deviceId }

            val conflicts = concurrently(devices.size) { index ->
                push(userId, devices[index], "dutyDays", "2026-12-26" to DutyDayDetail("T$index"), changedAt = now + index)
            }.map { it.getOrThrow().conflicts }

            val day = syncLedger.pull(userId, null).changes.getValue("dutyDays").single()
            assertThat((day.value as DutyDayDetail).typeId).isEqualTo("T5")
            assertThat(conflicts.last().map { it.kept }).doesNotContain(SyncSide.STORED)
            // 처음 도착한 하나만 빼고 모두 겹친 것을 안다
            assertThat(conflicts.count { it.isNotEmpty() }).isEqualTo(devices.size - 1)
        }
    }

    @Test
    fun `여러 사람이 한꺼번에 처음 보내도 서로 막지 않는다`() {
        val users = List(8) { createUser().let { it to createDevice(it).deviceId } }

        concurrently(users.size) { index ->
            val (userId, deviceId) = users[index]
            push(userId, deviceId, "dutyDays", "2026-12-26" to DutyDayDetail("D"))
        }.forEach { it.getOrThrow() }

        assertThat(users).allSatisfy { (userId) -> assertThat(syncLedger.pull(userId, null).changes).hasSize(1) }
    }

    @Test
    fun `받는 요청과 보내는 요청이 겹쳐도 cursor 뒤에 빠지는 변경이 없다`() {
        val userId = createUser()
        val writer = createDevice(userId).deviceId
        val dates = List(60) { LocalDate.of(2026, 10, 1).plusDays(it.toLong()).toString() }
        val received = HashSet<String>()

        concurrently(2) { index ->
            if (index == 0) dates.forEach { push(userId, writer, "dutyDays", it to DutyDayDetail("D")) }
            else {
                var cursor: String? = null
                while (received.size < dates.size) {
                    val response = syncLedger.pull(userId, SyncCursor.parseOrNull(cursor))
                    response.changes["dutyDays"].orEmpty().mapTo(received) { it.key }
                    cursor = response.cursor
                }
            }
        }.forEach { it.getOrThrow() }

        assertThat(received).containsExactlyInAnyOrderElementsOf(dates)
    }

    @Test
    fun `근무 종류 ID 는 대소문자를 구분한다`() {
        val userId = createUser()
        val deviceId = createDevice(userId).deviceId

        push(
            userId, deviceId, "dutyTypes",
            "D" to DutyTypeDetail(letter = "D", name = "데이", kind = DutyKind.DAY),
            "d" to DutyTypeDetail(letter = "d", name = "당직", kind = DutyKind.CALL),
        )

        val types = syncLedger.pull(userId, null).changes.getValue("dutyTypes").associate { it.key to (it.value as DutyTypeDetail).name }
        assertThat(types).isEqualTo(mapOf("D" to "데이", "d" to "당직"))
    }

    private fun push(
        userId: Long,
        deviceId: Long,
        collection: String,
        vararg values: Pair<String, SyncValue>,
        changedAt: Long = now,
    ) = syncLedger.exchange(
        userId, deviceId,
        SyncRequest(
            sentAt = System.currentTimeMillis(),
            changes = mapOf(collection to values.map { (key, value) -> SyncChangeRequest(key, changedAt, objectMapper.valueToTree(value)) }),
        ),
    )
}
