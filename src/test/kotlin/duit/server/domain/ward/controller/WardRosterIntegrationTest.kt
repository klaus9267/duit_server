package duit.server.domain.ward.controller

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.NullNode
import duit.server.domain.duty.entity.DutyDayDetail
import duit.server.domain.duty.entity.DutyDayId
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.duty.repository.DutyTypeRepository
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.service.SyncLedger
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth

@DisplayName("/api/v1/ward/rosters - 병동의 한 달 근무표")
class WardRosterIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var dutyDayRepository: DutyDayRepository

    @Autowired
    private lateinit var dutyTypeRepository: DutyTypeRepository

    @Autowired
    private lateinit var syncLedger: SyncLedger

    private val ward by lazy { WardClient(objectMapper, ::call) }
    private val month = YearMonth.now()
    private var yerin: Long = 0
    private var harin: Long = 0
    private lateinit var token: String

    @BeforeEach
    fun setUp() {
        yerin = createUser("예린")
        harin = createUser("하린")
        token = ward.open(yerin)
    }

    private fun joinHarin(visibility: String = "JOINED_MONTH") =
        ward.join(token, harin, "김하린", visibility).andExpect(status().isOk)

    @Nested
    @DisplayName("올리기와 보기")
    inner class Upload {

        @Test
        fun `나, 들어온 사람, 가린 이름 순서로 보이고 온전한 이름은 남지 않는다`() {
            joinHarin()

            val response = ward.upload(yerin, month, "임수아" to "E E", "김하린" to "D -", "남궁민수" to "O N", "강예린" to "N O").andExpect(status().isOk)

            assertThat(names(response.json())).containsExactly("강예린", "김하린", "임○아", "남○민수")
            assertThat(response.json()["uploaderName"].textValue()).isEqualTo("강예린")
            // 하린의 달력은 곧이어 채워지고, 하린이 보면 자기가 맨 위다
            await().atMost(FILL).untilAsserted { assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D")) }
            val seen = ward.roster(harin, month)
            assertThat(names(seen)).containsExactly("김하린", "강예린", "임○아", "남○민수")
            assertThat(seen["people"].map { it["memberId"].isNull }).containsExactly(false, false, true, true)
            assertThat(duties(seen, "강예린")).isEqualTo(mapOf("NIGHT" to listOf(1), "OFF" to listOf(2)))
            assertThat(duties(seen, "임○아")).isEqualTo(mapOf("EVENING" to listOf(1, 2)))

            assertThat(ward.mine(yerin)["ward"]["waitingNames"].map(JsonNode::textValue)).containsExactly("임○아", "남○민수")
            assertThat(storedText()).doesNotContain("수아", "궁민수")
        }

        @Test
        fun `올리지 않은 달에는 들어온 사람이 달력에 적은 근무만 보인다`() {
            joinHarin()
            createDuties(yerin, month.atDay(3) to "D")

            val seen = ward.roster(harin, month)

            assertThat(seen["uploadedAt"].isNull).isTrue()
            assertThat(names(seen)).containsExactly("김하린", "강예린")
            assertThat(duties(seen, "강예린")).isEqualTo(mapOf("DAY" to listOf(3)))
            assertThat(seen["people"].map { it["inRoster"].booleanValue() }).containsExactly(false, false)
        }

        @Test
        fun `휴가는 이름 없이 휴가로만 보인다`() {
            joinHarin()

            ward.upload(yerin, month, "강예린" to "sk", "임수아" to "sl hf").andExpect(status().isOk)

            val seen = ward.roster(harin, month)
            assertThat(seen["people"].flatMap { it["duties"] }.map { it["kind"].textValue() to it["name"].isNull }.toSet()).containsExactly("LEAVE" to true)
            assertThat(seen["people"].flatMap { it["duties"] }.map { it["letter"].isNull }).doesNotContain(false)
        }

        @Test
        fun `맡긴 사람만 올리는 병동이면 다른 사람은 올리지 못한다`() {
            joinHarin()
            call(PUT, "/api/v1/ward/rules", yerin, mapOf("approvalRequired" to false, "openUpload" to false)).andExpect(status().isOk)

            ward.upload(harin, month, "김하린" to "D").andExpect(status().isForbidden)

            val memberId = ward.mine(harin)["ward"]["me"]["memberId"]
            call(PUT, "/api/v1/ward/members/$memberId", harin, mapOf("uploader" to true)).andExpect(status().isForbidden)
            call(PUT, "/api/v1/ward/members/$memberId", yerin, mapOf("uploader" to true)).andExpect(status().isOk)
            assertThat(ward.mine(harin)["ward"]["me"]["canUpload"].booleanValue()).isTrue()
            ward.upload(harin, month, "김하린" to "D").andExpect(status().isOk)
        }

        @Test
        fun `받을 수 없는 근무표는 이유를 알려 주되 이름은 말하지 않는다`() {
            val days = month.lengthOfMonth()

            assertRejected(ward.upload(yerin, month, "강예린" to "D", "임수아" to "D", "임 수아" to "E").andExpect(status().isBadRequest).json(), "2, 3번째 줄")
            assertRejected(ward.upload(yerin, month, "임수아" to "X").andExpect(status().isBadRequest).json(), "1번째 줄")
            assertRejected(ward.upload(yerin, month, "임수아" to List(days + 1) { "D" }.joinToString(" ")).andExpect(status().isBadRequest).json(), "1번째 줄")
            ward.upload(yerin, month).andExpect(status().isBadRequest)
            ward.upload(yerin, month, " " to "D").andExpect(status().isBadRequest)

            assertThat(ward.roster(yerin, month)["uploadedAt"].isNull).isTrue()
        }

        private fun assertRejected(response: JsonNode, line: String) {
            assertThat(response["message"].textValue()).contains(line).doesNotContain("수아")
        }

        @ParameterizedTest(name = "{0}달 뒤 → {1}")
        @CsvSource("-13, 400", "-12, 200", "12, 200", "13, 400")
        fun `지난 1년부터 앞으로 1년까지 올리고 본다`(months: Long, expected: Int) {
            ward.upload(yerin, month.plusMonths(months), "강예린" to "D").andExpect(status().`is`(expected))
            call(GET, "/api/v1/ward/rosters/${month.plusMonths(months)}", yerin).andExpect(status().`is`(expected))
        }

        @Test
        fun `병동에 들어가 있지 않으면 보지도 올리지도 못한다`() {
            call(GET, "/api/v1/ward/rosters/$month", harin).andExpect(status().isNotFound)
            ward.upload(harin, month, "김하린" to "D").andExpect(status().isNotFound)
        }

        private fun storedText(): String = transactionTemplate.execute {
            @Suppress("UNCHECKED_CAST")
            val people = entityManager.createNativeQuery(
                "SELECT CONCAT(p.masked_name, p.name_hash) FROM ward_people p JOIN wards w ON w.id = p.ward_id WHERE w.hospital = :hospital"
            ).setParameter("hospital", ward.hospital).resultList as List<String>
            people.joinToString()
        }!!
    }

    @Nested
    @DisplayName("내 달력에 옮기기")
    inner class Calendar {

        @Test
        fun `들어오면 올라와 있던 달이 모두 채워진다`() {
            ward.upload(yerin, month, "김하린" to "D E").andExpect(status().isOk)
            ward.upload(yerin, month.plusMonths(1), "김하린" to "N").andExpect(status().isOk)

            joinHarin()

            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D", 2 to "E"))
            assertThat(calendar(harin, month.plusMonths(1))).isEqualTo(mapOf(1 to "N"))
        }

        @Test
        fun `다시 올리면 따로 고친 날만 그대로 두고 무엇이 다른지 알려 준다`() {
            joinHarin()
            ward.upload(harin, month, "김하린" to "D D D D -").andExpect(status().isOk)
            write(harin, 2 to "E", 3 to null)

            ward.upload(harin, month, "김하린" to "O N N - O").andExpect(status().isOk)

            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "O", 2 to "E", 5 to "O"))
            assertThat(differences(ward.roster(harin, month))).isEqualTo(mapOf(2 to "N", 3 to "N"))
            // 근무표에 맞추면 그 뒤로는 다시 근무표를 따른다
            write(harin, 2 to "N")
            ward.upload(harin, month, "김하린" to "O D - - O").andExpect(status().isOk)
            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "O", 2 to "D", 5 to "O"))
            assertThat(differences(ward.roster(harin, month))).isEmpty()
        }

        @Test
        fun `근무표를 다시 올리기 전에 적고 늦게 보낸 연장 근무도 남고, 근무는 새 근무표를 따른다`() {
            joinHarin()
            ward.upload(harin, month, "김하린" to "D").andExpect(status().isOk)
            val seen = syncLedger.pull(harin, null).cursor
            val written = System.currentTimeMillis()
            ward.upload(harin, month, "김하린" to "N").andExpect(status().isOk)

            val overtime = SyncChangeRequest(
                key = month.atDay(1).toString(),
                changedAt = written,
                value = objectMapper.valueToTree(mapOf("typeId" to "D", "overtimeMinutes" to 40)),
                changedFields = setOf("overtimeMinutes"),
            )
            exchange(harin, seen, "dutyDays", listOf(overtime))

            val day = transactionTemplate.execute { dutyDayRepository.findAllById(listOf(DutyDayId(harin, month.atDay(1)))).single() }!!
            assertThat(day.detail).isEqualTo(DutyDayDetail(typeId = "N", overtimeMinutes = 40))
        }

        @Test
        fun `새 근무표에서 빠지거나 근무표를 지우면 근무표를 따르던 날만 빈다`() {
            joinHarin()
            ward.upload(harin, month, "김하린" to "D D D", "강예린" to "E").andExpect(status().isOk)
            write(harin, 2 to "O")

            ward.upload(yerin, month, "강예린" to "E").andExpect(status().isOk)
            await().atMost(FILL).untilAsserted { assertThat(calendar(harin)).isEqualTo(mapOf(2 to "O")) }

            ward.upload(harin, month, "김하린" to "N N N", "강예린" to "E").andExpect(status().isOk)
            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "N", 2 to "O", 3 to "N"))
            repeat(2) { call(DELETE, "/api/v1/ward/rosters/$month", harin).andExpect(status().isNoContent) }

            assertThat(calendar(harin)).isEqualTo(mapOf(2 to "O"))
            assertThat(ward.roster(harin, month)["uploadedAt"].isNull).isTrue()
        }

        @Test
        fun `근무표는 올린 사람과 병동을 맡은 사람만 지운다`() {
            joinHarin()
            ward.upload(yerin, month, "강예린" to "E").andExpect(status().isOk)
            call(DELETE, "/api/v1/ward/rosters/$month", harin).andExpect(status().isForbidden)

            ward.upload(harin, month, "강예린" to "D").andExpect(status().isOk)
            call(DELETE, "/api/v1/ward/rosters/$month", yerin).andExpect(status().isNoContent)
        }

        @Test
        fun `올린 사람이 직접 만든 근무 종류도 내가 쓰는 종류로 옮겨진다`() {
            joinHarin()
            // 하린은 글자 M 을 다른 ID 로 쓰고 있다
            call(PUT, "/api/v1/ward/membership", harin, mapOf("visibility" to "ALL", "rosterAlarm" to false)).andExpect(status().isOk)
            sync(harin, "dutyTypes", "myMid123" to mapOf("letter" to "M", "name" to "미드", "kind" to "DAY", "startMinute" to 600, "endMinute" to 1080))

            val types = listOf(
                mapOf("id" to "D", "letter" to "데", "name" to "데이", "kind" to "DAY", "startMinute" to 390, "endMinute" to 900),
                mapOf("id" to "yerinMid", "letter" to "M", "name" to "중간번", "kind" to "DAY", "startMinute" to 660, "endMinute" to 1140),
                mapOf("id" to "yerinLed", "letter" to "차", "name" to "책임", "kind" to "DAY", "startMinute" to 420, "endMinute" to 960),
            )
            ward.upload(yerin, month, "김하린" to "D yerinMid yerinLed yerinLed", types = types).andExpect(status().isOk)

            await().atMost(FILL).untilAsserted { assertThat(calendar(harin)).hasSize(4) }
            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D", 2 to "myMid123", 3 to "yerinLed", 4 to "yerinLed"))
            val added = transactionTemplate.execute { dutyTypeRepository.findAllByUserId(harin) }!!.single { it.key == "yerinLed" }
            assertThat(added.detail.name).isEqualTo("책임")
            // 이미 쓰던 기본 종류는 바꾸지 않는다
            assertThat(duties(ward.roster(yerin, month), "김하린")).isEqualTo(mapOf("DAY" to listOf(1, 2, 3, 4)))
        }

        @Test
        fun `근무표보다 먼저 들어왔어도 이름이 같으면 채워지고, 이름이 다르면 고쳐서 찾는다`() {
            joinHarin()
            val yujin = createUser("유진").also { ward.join(token, it, "최유진").andExpect(status().isOk) }

            ward.upload(yerin, month, "김하린" to "D", "최유진A" to "N", "최유진B" to "E").andExpect(status().isOk)
            await().atMost(FILL).untilAsserted { assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D")) }
            assertThat(ward.mine(yujin)["ward"]["me"]["inRoster"].booleanValue()).isFalse()
            assertThat(calendar(yujin)).isEmpty()

            assertThat(rename(yujin, "최유진B").andExpect(status().isOk).json()["ward"]["me"]["name"].textValue()).isEqualTo("최유진B")
            assertThat(calendar(yujin)).isEqualTo(mapOf(1 to "E"))
            // 잘못 골랐으면 다시 고른다. 앞 사람의 근무는 빠진다
            rename(yujin, "최유진A").andExpect(status().isOk)
            assertThat(calendar(yujin)).isEqualTo(mapOf(1 to "N"))
            rename(yujin, "김하린").andExpect(status().isConflict)
            rename(yujin, "없는사람").andExpect(status().isNotFound)
        }

        @Test
        fun `근무표에 없는 이름으로도 고칠 수 있고, 다음 근무표에 그 이름이 있으면 이어진다`() {
            val yujin = createUser("유진").also { ward.join(token, it, "최유짐").andExpect(status().isOk) }
            rename(yujin, "최유진").andExpect(status().isNotFound)
            assertThat(rename(yujin, "최유진", evenIfMissing = true).andExpect(status().isOk).json()["ward"]["me"]["name"].textValue()).isEqualTo("최유진")

            ward.upload(yerin, month, "최유진" to "N").andExpect(status().isOk)
            await().atMost(FILL).untilAsserted { assertThat(calendar(yujin)).isEqualTo(mapOf(1 to "N")) }

            // 근무표에 있던 이름에서 없는 이름으로 바꾸면 그 이름의 근무는 빠진다
            val me = rename(yujin, "최유나", evenIfMissing = true).andExpect(status().isOk).json()["ward"]["me"]
            assertThat(me["inRoster"].booleanValue()).isFalse()
            assertThat(calendar(yujin)).isEmpty()
        }

        private fun rename(userId: Long, name: String, evenIfMissing: Boolean = false) =
            call(PUT, "/api/v1/ward/my-name", userId, mapOf("name" to name, "evenIfMissing" to evenIfMissing))
    }

    @Nested
    @DisplayName("들어오지 않은 사람이 왜 쉬는지")
    inner class Reasons {

        private val types = listOf(
            mapOf("id" to "yerinSick", "letter" to "입", "name" to "입원", "kind" to "LEAVE"),
            mapOf("id" to "yerinOff", "letter" to "진", "name" to "진료 오프", "kind" to "OFF"),
            mapOf("id" to "yerinHalf", "letter" to "½", "name" to "반반차", "kind" to "LEAVE", "leaveQuarters" to 1),
        )

        @Test
        fun `오프인지 휴가인지만 저장하고, 들어온 사람의 것은 그대로 저장한다`() {
            joinHarin()
            val duties = "D sk V sl yerinSick yerinOff em hf yerinHalf - O"

            ward.upload(yerin, month, "임수아" to duties, "김하린" to duties, types = types).andExpect(status().isOk)

            assertThat(stored("임○아")).isEqualTo("D ~leave ~leave ~leave ~leave O em hf yerinHalf - O")
            assertThat(stored("김○린")).isEqualTo(duties)
            val seen = ward.roster(yerin, month)
            assertThat(duties(seen, "임○아")).isEqualTo(mapOf("DAY" to listOf(1), "LEAVE" to listOf(2, 3, 4, 5, 8, 9), "OFF" to listOf(6, 7, 11)))
        }

        @Test
        fun `나중에 들어오면 달력에 휴가로 채워지고, 그 뒤에 올라온 근무표부터 무슨 휴가인지 채워진다`() {
            ward.upload(yerin, month, "김하린" to "D sk sk").andExpect(status().isOk)
            ward.upload(yerin, month.plusMonths(1), "김하린" to "sl").andExpect(status().isOk)

            joinHarin()

            val leave = calendar(harin).getValue(2)
            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D", 2 to leave, 3 to leave))
            assertThat(calendar(harin, month.plusMonths(1))).isEqualTo(mapOf(1 to leave))
            val added = transactionTemplate.execute { dutyTypeRepository.findAllByUserId(harin) }!!.single()
            assertThat(added.key).isEqualTo(leave).matches("[A-Za-z0-9]{1,16}")
            assertThat(listOf(added.detail.letter, added.detail.name, added.detail.leaveQuarters)).containsExactly("휴", "휴가", 0)

            ward.upload(harin, month, "김하린" to "D sk sk").andExpect(status().isOk)
            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D", 2 to "sk", 3 to "sk"))
        }

        @Test
        fun `내보내거나 이름을 바꿔 풀린 사람의 줄에서도 지운다`() {
            joinHarin()
            ward.upload(yerin, month, "김하린" to "D sk", "최유진" to "E").andExpect(status().isOk)
            val memberId = ward.mine(harin)["ward"]["me"]["memberId"]

            call(DELETE, "/api/v1/ward/members/$memberId", yerin).andExpect(status().isNoContent)

            assertThat(stored("김○린")).isEqualTo("D ~leave")
            assertThat(calendar(harin)).isEqualTo(mapOf(1 to "D", 2 to "sk"))

            val yujin = createUser("유진").also { ward.join(token, it, "최유진").andExpect(status().isOk) }
            ward.upload(yujin, month, "최유진" to "sk", "강예린" to "D").andExpect(status().isOk)
            call(PUT, "/api/v1/ward/my-name", yujin, mapOf("name" to "최유나", "evenIfMissing" to true)).andExpect(status().isOk)
            assertThat(stored("최○진")).isEqualTo("~leave")
        }

        /** 그 달에 저장된 한 사람의 줄을 [WardClient.upload] 와 같은 모양으로 읽는다 */
        private fun stored(maskedName: String): String = transactionTemplate.execute {
            entityManager.createNativeQuery(
                "SELECT r.duties FROM ward_roster_rows r JOIN ward_people p ON p.id = r.person_id " +
                    "JOIN ward_rosters ro ON ro.id = r.roster_id JOIN wards w ON w.id = p.ward_id " +
                    "WHERE w.hospital = :hospital AND p.masked_name = :maskedName AND ro.month_start = :monthStart"
            ).setParameter("hospital", ward.hospital).setParameter("maskedName", maskedName).setParameter("monthStart", month.atDay(1))
                .singleResult as String
        }!!.split(',').joinToString(" ") { it.ifEmpty { "-" } }
    }

    @Nested
    @DisplayName("언제부터 보일지")
    inner class Visibility {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = ["JOINED_MONTH", "TODAY", "ALL"])
        fun `고른 때부터의 근무만 병동에 보이고, 나에게는 모두 보인다`(visibility: String) {
            val today = LocalDate.now()
            val dates = listOf(month.minusMonths(1).atEndOfMonth(), today.minusDays(1), today, month.plusMonths(1).atDay(1))
            createDuties(harin, *dates.distinct().map { it to "D" }.toTypedArray())
            joinHarin(visibility)

            val visibleFrom = when (visibility) {
                "JOINED_MONTH" -> month.atDay(1)
                "TODAY" -> today
                else -> LocalDate.MIN
            }
            val months = listOf(month.minusMonths(1), month, month.plusMonths(1))
            val seen = { viewer: Long -> months.flatMap { datesOf(ward.roster(viewer, it), "김하린") } }
            assertThat(seen(yerin)).containsExactlyElementsOf(dates.distinct().sorted().filter { it >= visibleFrom })
            assertThat(seen(harin)).containsExactlyElementsOf(dates.distinct().sorted())
        }

        private fun datesOf(roster: JsonNode, name: String): List<LocalDate> =
            person(roster, name)["duties"].flatMap { it["dates"] }.map { LocalDate.parse(it.textValue()) }.sorted()
    }

    private fun names(roster: JsonNode): List<String> = roster["people"].map { it["name"].textValue() }

    private fun person(roster: JsonNode, name: String): JsonNode = roster["people"].single { it["name"].textValue() == name }

    /** 근무의 뜻마다 그 근무를 한 날 */
    private fun duties(roster: JsonNode, name: String): Map<String, List<Int>> =
        person(roster, name)["duties"].groupBy({ it["kind"].textValue() }) { duty -> duty["dates"].map { LocalDate.parse(it.textValue()).dayOfMonth } }
            .mapValues { it.value.flatten().sorted() }

    private fun differences(roster: JsonNode): Map<Int, String> =
        roster["differences"].associate { LocalDate.parse(it["date"].textValue()).dayOfMonth to it["typeId"].textValue() }

    private fun calendar(userId: Long, month: YearMonth = this.month): Map<Int, String> =
        dutyDayRepository.findDutyDays(listOf(userId), month.atDay(1), month.atEndOfMonth()).associate { it.date.dayOfMonth to it.typeId }

    /** 사람이 달력에서 고친다. null 이면 그날을 지운다 */
    private fun write(userId: Long, vararg days: Pair<Int, String?>) =
        sync(userId, "dutyDays", *days.map { (day, typeId) -> month.atDay(day).toString() to typeId?.let { mapOf("typeId" to it) } }.toTypedArray())

    /** 달력을 받아 본 새 기기에서 고친다 */
    private fun sync(userId: Long, collection: String, vararg values: Pair<String, Map<String, Any?>?>) {
        val now = System.currentTimeMillis()
        val changes = values.map { (key, value) -> SyncChangeRequest(key, now, value?.let { objectMapper.valueToTree<JsonNode>(it) } ?: NullNode.instance) }
        exchange(userId, syncLedger.pull(userId, null).cursor, collection, changes)
    }

    private fun exchange(userId: Long, cursor: String?, collection: String, changes: List<SyncChangeRequest>) {
        val request = SyncRequest(cursor = cursor, sentAt = System.currentTimeMillis(), changes = mapOf(collection to changes))
        assertThat(syncLedger.exchange(userId, createDevice(userId).deviceId, request).rejected).isEmpty()
    }

    companion object {
        private val FILL: Duration = Duration.ofSeconds(10)
    }
}
