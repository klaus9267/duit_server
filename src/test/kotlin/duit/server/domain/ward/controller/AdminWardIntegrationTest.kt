package duit.server.domain.ward.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.user.entity.User
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WardClient
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PUT
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.YearMonth

@DisplayName("/api/v1/admin/wards - 근무표에서 빼 달라고 한 사람")
class AdminWardIntegrationTest : CommittedIntegrationTestSupport() {

    private val ward by lazy { WardClient(objectMapper, ::call) }
    private val month = YearMonth.now()
    private var admin: Long = 0
    private var yerin: Long = 0
    private lateinit var token: String

    @BeforeEach
    fun setUp() {
        admin = createUser("관리자")
        transactionTemplate.executeWithoutResult {
            entityManager.persist(TestFixtures.admin(user = entityManager.find(User::class.java, admin), adminId = "ward-admin-$admin"))
        }
        yerin = createUser("예린")
        token = ward.open(yerin)
    }

    @Test
    fun `빼면 올라온 근무표에서 지워지고, 다시 올려도 저장하지 않는다`() {
        upload(month)
        upload(month.plusMonths(1))

        val response = optOut("임 수아").andExpect(status().isOk).json()

        assertThat(response["removedMonths"].map(JsonNode::textValue)).containsExactly("$month", "${month.plusMonths(1)}")
        assertThat(names(month)).containsExactly("강예린", "최○진")
        upload(month)
        assertThat(names(month)).containsExactly("강예린", "최○진")
        assertThat(ward.mine(yerin)["ward"]["waitingNames"].map(JsonNode::textValue)).containsExactly("최○진")
        assertThat(optOut("임수아").andExpect(status().isOk).json()["removedMonths"]).isEmpty()
        assertThat(storedNames()).hasSize(2)
    }

    @Test
    fun `근무표에 없는 이름도 미리 빼 두고, 잘못 뺀 것은 되돌린다`() {
        assertThat(optOut("임수아").andExpect(status().isOk).json()["removedMonths"]).isEmpty()
        upload(month)
        assertThat(names(month)).containsExactly("강예린", "최○진")

        repeat(2) { optOut("임수아", optedOut = false).andExpect(status().isOk) }
        upload(month)

        assertThat(names(month)).containsExactly("강예린", "임○아", "최○진")
    }

    @Test
    fun `들어온 회원은 뺄 수 없고, 빼 둔 사람이 스스로 들어오면 보이다가 내보내면 다시 빠진다`() {
        optOut("강예린").andExpect(status().isConflict)
        optOut("임수아").andExpect(status().isOk)
        val sua = createUser("수아").also { ward.join(token, it, "임수아").andExpect(status().isOk) }

        upload(month)
        assertThat(names(month)).containsExactly("강예린", "임수아", "최○진")

        call(DELETE, "/api/v1/ward/members/${ward.mine(sua)["ward"]["me"]["memberId"]}", yerin).andExpect(status().isNoContent)
        assertThat(names(month)).containsExactly("강예린", "최○진")
        upload(month)
        assertThat(names(month)).containsExactly("강예린", "최○진")
    }

    @Test
    fun `병원이나 병동 이름으로 병동을 찾고, 관리자만 쓴다`() {
        val found = asAdmin(GET, "$ADMIN?keyword=${ward.hospital}").andExpect(status().isOk).json().single()

        assertThat(found["name"].textValue()).isEqualTo("72병동")
        assertThat(found["memberCount"].longValue()).isEqualTo(1)
        assertThat(asAdmin(GET, "$ADMIN?keyword=없는병원이름").andExpect(status().isOk).json()).isEmpty()
        call(GET, "$ADMIN?keyword=72", yerin).andExpect(status().isForbidden)
        call(PUT, "$ADMIN/${found["id"]}/opt-outs", yerin, mapOf("name" to "임수아", "optedOut" to true)).andExpect(status().isForbidden)
        asAdmin(PUT, "$ADMIN/${Long.MAX_VALUE}/opt-outs", mapOf("name" to "임수아", "optedOut" to true)).andExpect(status().isNotFound)
    }

    private fun upload(month: YearMonth) =
        ward.upload(yerin, month, "강예린" to "D", "임수아" to "E", "최유진" to "N").andExpect(status().isOk)

    private fun names(month: YearMonth): List<String> = ward.roster(yerin, month)["people"].map { it["name"].textValue() }

    private fun optOut(name: String, optedOut: Boolean = true): ResultActions =
        asAdmin(PUT, "$ADMIN/$wardId/opt-outs", mapOf("name" to name, "optedOut" to optedOut))

    private val wardId: Long by lazy { asAdmin(GET, "$ADMIN?keyword=${ward.hospital}").json().single()["id"].longValue() }

    private fun storedNames(): List<*> = transactionTemplate.execute {
        entityManager.createNativeQuery("SELECT masked_name FROM ward_people WHERE ward_id = :wardId").setParameter("wardId", wardId).resultList
    }!!

    private fun asAdmin(method: HttpMethod, path: String, body: Any? = null): ResultActions = mockMvc.perform(
        request(method, path).header("Authorization", adminAuthHeader(admin)).apply {
            body?.let { contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(it)) }
        }
    )

    companion object {
        private const val ADMIN = "/api/v1/admin/wards"
    }
}
