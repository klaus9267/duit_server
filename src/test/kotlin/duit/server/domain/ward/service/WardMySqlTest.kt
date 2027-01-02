package duit.server.domain.ward.service

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.duty.repository.DutyDayRepository
import duit.server.domain.ward.entity.WardPerson
import duit.server.domain.ward.repository.WardMemberRepository
import duit.server.domain.ward.repository.WardPersonRepository
import duit.server.domain.ward.repository.WardRosterFillRepository
import duit.server.support.MySqlIntegrationTestSupport
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.LocalDateTime
import java.time.YearMonth

@DisplayName("병동 (MySQL) — 겹친 요청")
class WardMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var dutyDayRepository: DutyDayRepository

    @Autowired
    private lateinit var wardMemberRepository: WardMemberRepository

    @Autowired
    private lateinit var wardPersonRepository: WardPersonRepository

    @Autowired
    private lateinit var wardRosterFillRepository: WardRosterFillRepository

    @Autowired
    private lateinit var wardTransaction: WardTransaction

    private val ward by lazy { WardClient(objectMapper, ::call) }
    private val month = YearMonth.now()

    @Test
    fun `한 사람이 병동 만들기를 여러 번 눌러도 하나만 생기고, 여럿이 같은 이름으로 만들면 저마다 생긴다`() {
        val people = List(4) { createUser() }

        concurrently(8) { ward.create(people[it % 4]).status() }.forEach { assertThat(it.getOrThrow()).isEqualTo(201) }

        assertThat(people).allSatisfy { assertThat(ward.mine(it)["ward"]["members"]).hasSize(1) }
        assertThat(people.map { ward.invite(it)["code"].textValue() }.toSet()).hasSize(4)
        assertThat(wardCount()).isEqualTo(4)
    }

    @Test
    fun `여러 사람이 한꺼번에 들어와도 모두 들어오고, 근무표에 적힌 근무가 채워진다`() {
        val owner = createUser()
        val token = ward.open(owner)
        val people = List(8) { createUser() }
        ward.upload(owner, month, *people.indices.map { "간호사$it" to "D E" }.toTypedArray()).andExpect(status().isOk)

        concurrently(people.size) { ward.join(token, people[it], "간호사$it").status() }.forEach { assertThat(it.getOrThrow()).isEqualTo(200) }

        assertThat(ward.mine(owner)["ward"]["members"]).hasSize(9)
        assertThat(people).allSatisfy { assertThat(calendar(it)).isEqualTo("D E") }
    }

    @Test
    fun `근무표의 한 이름을 여럿이 한꺼번에 골라도 한 사람만 들어온다`() {
        repeat(3) { round ->
            val owner = createUser()
            ward.create(owner, name = "7${round}병동").andExpect(status().isCreated)
            val token = ward.invite(owner)["url"].textValue().substringAfterLast('/')
            ward.upload(owner, month, "김하린" to "N").andExpect(status().isOk)
            val people = List(5) { createUser() }

            val statuses = concurrently(people.size) { ward.join(token, people[it], "김하린").status() }.map { it.getOrThrow() }

            assertThat(statuses.sorted()).isEqualTo(listOf(200) + List(4) { 409 })
            assertThat(people.count { calendar(it) == "N" }).isEqualTo(1)
        }
    }

    @Test
    fun `올리기, 들어오기, 내 달력 고치기가 겹쳐도 모두의 달력이 마지막 근무표와 같다`() {
        repeat(3) { round ->
            val owner = createUser()
            ward.create(owner, name = "8${round}병동", myName = "간호사0").andExpect(status().isCreated)
            val token = ward.invite(owner)["url"].textValue().substringAfterLast('/')
            val people = listOf(owner) + List(4) { createUser() }
            people.drop(1).take(2).forEachIndexed { index, user -> ward.join(token, user, "간호사${index + 1}").andExpect(status().isOk) }
            val roster = { typeId: String -> people.indices.map { "간호사$it" to "$typeId $typeId" }.toTypedArray() }

            concurrently(6) { index ->
                when (index) {
                    0, 1, 2 -> ward.upload(people[index], month, *roster(listOf("D", "E", "N")[index])).status()
                    3, 4 -> ward.join(token, people[index], "간호사$index").status()
                    else -> call(PUT, "/api/v1/ward/membership", people[1], mapOf("visibility" to "ALL", "rosterAlarm" to true)).status()
                }
            }.forEach { assertThat(it.getOrThrow()).isEqualTo(200) }

            await().atMost(Duration.ofSeconds(10)).untilAsserted { assertThat(leftFills()).isZero() }
            val saved = ward.roster(owner, month)["people"].flatMap { person -> person["duties"].map { it["letter"].textValue() } }.toSet().single()
            assertThat(people).allSatisfy { assertThat(calendar(it)).isEqualTo("$saved $saved") }
        }
    }

    @Test
    fun `받기, 내보내기, 나가기, 탈퇴가 겹쳐도 모두 끝나고 병동을 맡은 사람은 언제나 한 명이다`() {
        repeat(3) { round ->
            val owner = createUser()
            ward.create(owner, name = "9${round}병동", approvalRequired = true).andExpect(status().isCreated)
            val token = ward.invite(owner)["url"].textValue().substringAfterLast('/')
            val people = List(4) { createUser() }
            ward.upload(owner, month, *people.indices.map { "간호사$it" to "D" }.toTypedArray()).andExpect(status().isOk)
            people.forEachIndexed { index, user -> ward.join(token, user, "간호사$index").andExpect(status().isOk) }
            val requests = ward.mine(owner)["ward"]["requests"].toList()
            requests.take(3).forEach { accept(owner, it).andExpect(status().isOk) }
            val memberIds = ward.mine(owner)["ward"]["members"].map { it["memberId"].longValue() }

            concurrently(5) { index ->
                when (index) {
                    0 -> accept(owner, requests[3]).status()
                    1 -> call(DELETE, "/api/v1/ward/members/${memberIds[1]}", owner).status()
                    2 -> call(POST, "/api/v1/ward/leave", people[1], emptyMap<String, Any>()).status()
                    3 -> call(DELETE, "/api/v1/users", people[2]).status()
                    else -> ward.upload(owner, month, *people.indices.map { "간호사$it" to "E" }.toTypedArray()).status()
                }
            }.forEach { assertThat(it.getOrThrow()).isIn(200, 204) }

            val seen = ward.mine(owner)["ward"]["members"]
            assertThat(seen.map { it["name"].textValue() }).containsExactly("강예린", "간호사3")
            assertThat(seen.map { it["owner"].booleanValue() }).containsExactly(true, false)
        }
    }

    @Test
    fun `한꺼번에 온 요청이라 때가 같아도, 다시 남긴 것을 앞서 옮기던 쪽이 지우지 못한다`() {
        val userId = createUser()
        val monthStart = month.atDay(1)
        val now = LocalDateTime.now()
        transactionTemplate.executeWithoutResult { wardRosterFillRepository.request(userId, monthStart, now) }
        val first = transactionTemplate.execute { wardRosterFillRepository.findAllByUser(userId) }!!.single()

        transactionTemplate.executeWithoutResult { wardRosterFillRepository.request(userId, monthStart, now) }
        transactionTemplate.executeWithoutResult { wardRosterFillRepository.deleteDone(userId, monthStart, first.requestCount) }

        assertThat(leftFills()).isEqualTo(1)
    }

    @Test
    fun `병동을 바꾸는 사이에 탈퇴한 사람이 있으면 처음부터 다시 한다`() {
        val owner = createUser()
        val token = ward.open(owner)
        val leaving = createUser()
        ward.join(token, leaving, "간호사1").andExpect(status().isOk)
        val wardId = transactionTemplate.execute { wardMemberRepository.findAllByUser(owner).single().ward.id!! }!!

        val attempts = mutableListOf<Int>()
        wardTransaction.run(wardId) { locked ->
            attempts += locked.members.size
            if (attempts.size == 1) {
                concurrently(1) { call(DELETE, "/api/v1/users", leaving).status() }.forEach { assertThat(it.getOrThrow()).isEqualTo(204) }
            }
            // 앞서 읽은 사람을 가리키는 행을 넣는다
            locked.members.forEach {
                wardPersonRepository.save(WardPerson(ward = locked.ward, maskedName = it.name, nameHash = "${it.id}", member = it))
            }
        }

        assertThat(attempts).containsExactly(2, 1)
    }

    @Test
    fun `주소나 코드에 한글이 들어와도 없는 초대로 답한다`() {
        val userId = createUser()

        call(GET, "/api/v1/wards/open/없는초대", null).andExpect(status().isNotFound)
        ward.join("없는초대", userId, "김하린").andExpect(status().isNotFound)
        call(POST, "/api/v1/wards/find", null, mapOf("code" to "가나다라마바")).andExpect(status().isNotFound)
    }

    private fun accept(userId: Long, request: JsonNode): ResultActions = call(POST, "/api/v1/ward/requests/${request["id"]}/accept", userId)

    private fun wardCount(): Int = transactionTemplate.execute {
        entityManager.createNativeQuery("SELECT COUNT(*) FROM wards WHERE hospital = :hospital").setParameter("hospital", ward.hospital).singleResult as Number
    }!!.toInt()

    private fun leftFills(): Int = transactionTemplate.execute {
        entityManager.createNativeQuery("SELECT COUNT(*) FROM ward_roster_fills").singleResult as Number
    }!!.toInt()

    private fun calendar(userId: Long): String =
        dutyDayRepository.findDutyDays(listOf(userId), month.atDay(1), month.atEndOfMonth()).sortedBy { it.date }.joinToString(" ") { it.typeId }

    private fun ResultActions.status(): Int = andReturn().response.status
}
