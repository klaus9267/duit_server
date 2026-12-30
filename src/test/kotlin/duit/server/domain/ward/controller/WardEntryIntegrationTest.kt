package duit.server.domain.ward.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.WardClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime
import java.time.YearMonth

@DisplayName("/api/v1/wards - 병동 만들기와 들어가기")
class WardEntryIntegrationTest : CommittedIntegrationTestSupport() {

    private val ward by lazy { WardClient(objectMapper, ::call) }
    private val month = YearMonth.now()
    private var yerin: Long = 0
    private var harin: Long = 0

    @BeforeEach
    fun setUp() {
        yerin = createUser("예린")
        harin = createUser("하린")
    }

    @Nested
    @DisplayName("만들기")
    inner class Create {

        @Test
        fun `만든 사람이 병동을 맡고, 응답을 받지 못해 다시 보내도 하나만 생긴다`() {
            val created = ward.create(yerin).andExpect(status().isCreated).json()["ward"]

            assertThat(created["name"].textValue()).isEqualTo("72병동")
            assertThat(created["me"]["owner"].booleanValue()).isTrue()
            assertThat(created["me"]["canUpload"].booleanValue()).isTrue()
            assertThat(created["me"]["inRoster"].booleanValue()).isFalse()
            assertThat(created["members"].single()["name"].textValue()).isEqualTo("강예린")
            assertThat(ward.create(yerin).andExpect(status().isCreated).json()["ward"]).isEqualTo(created)
        }

        @ParameterizedTest(name = "‘{0}’")
        @ValueSource(strings = ["72병동", " 72 병동 "])
        fun `빈칸만 다른 이름이면 같은 병동이라 새로 만들지 못하고, 몇 명이 있는지 안다`(name: String) {
            ward.open(yerin)

            val found = lookUp(harin, name)
            ward.create(harin, name = name).andExpect(status().isConflict).andExpect(jsonPath("$.code").value("WARD_ALREADY_EXISTS"))

            assertThat(found["exists"].booleanValue()).isTrue()
            assertThat(found["memberCount"].intValue()).isEqualTo(1)
            assertThat(found["joined"].booleanValue()).isFalse()
            assertThat(lookUp(yerin, name)["joined"].booleanValue()).isTrue()
            assertThat(lookUp(harin, "71병동")["exists"].booleanValue()).isFalse()
        }

        @Test
        fun `오래 혼자 있던 병동은 이름을 내준다`() {
            ward.open(yerin)
            age("UPDATE wards SET created_at = :time WHERE hospital = :hospital", LocalDateTime.now().minusDays(8))

            assertThat(lookUp(harin, "72병동")["exists"].booleanValue()).isFalse()
            ward.create(harin, myName = "김하린").andExpect(status().isCreated)

            // 앞의 병동은 이름만 내주고 그대로 남는다
            assertThat(ward.mine(yerin)["ward"]["members"].single()["name"].textValue()).isEqualTo("강예린")
            assertThat(lookUp(yerin, "72병동")["joined"].booleanValue()).isFalse()
        }

        @Test
        fun `둘 이상 있는 병동은 오래돼도 이름을 지킨다`() {
            ward.join(ward.open(yerin), harin, "김하린").andExpect(status().isOk)
            age("UPDATE wards SET created_at = :time WHERE hospital = :hospital", LocalDateTime.now().minusDays(800))

            ward.create(createUser()).andExpect(status().isConflict)
        }

        @Test
        fun `다른 병동에 들어가 있으면 만들지 못한다`() {
            ward.open(yerin)

            ward.create(yerin, name = "71병동").andExpect(status().isConflict).andExpect(jsonPath("$.code").value("CONFLICT"))
        }

        @ParameterizedTest(name = "병원 ‘{0}’, 병동 ‘{1}’, 이름 ‘{2}’")
        @CsvSource("'  ', 72병동, 강예린", "가나대학교병원, 7, 강예린", "가나대학교병원, '7 ', 강예린", "가나대학교병원, 72병동, ' '")
        fun `이름이 비었거나 너무 짧으면 만들지 못한다`(hospital: String, name: String, myName: String) {
            ward.create(yerin, hospital = hospital, name = name, myName = myName).andExpect(status().isBadRequest)

            assertThat(ward.mine(yerin)["ward"].isNull).isTrue()
        }

        private fun lookUp(userId: Long, name: String): JsonNode =
            call(GET, "/api/v1/wards/lookup?hospital=${ward.hospital}&name=$name", userId).andExpect(status().isOk).json()
    }

    @Nested
    @DisplayName("초대")
    inner class Invite {

        @Test
        fun `로그인하지 않아도 코드나 링크로 병동과 사람 수를 본다`() {
            val token = ward.open(yerin)
            val code = ward.invite(yerin)["code"].textValue()

            val preview = open(token).andExpect(status().isOk).json()

            assertThat(preview["hospital"].textValue()).isEqualTo(ward.hospital)
            assertThat(preview["name"].textValue()).isEqualTo("72병동")
            assertThat(preview["memberCount"].intValue()).isEqualTo(1)
            assertThat(preview["joined"].booleanValue()).isFalse()
            assertThat(find(" ${code.lowercase().chunked(3).joinToString(" ")} ").andExpect(status().isOk).json()).isEqualTo(preview)
            assertThat(open(token, yerin).json()["joined"].booleanValue()).isTrue()
        }

        @Test
        fun `새 코드로 바꾸면 전에 보낸 코드와 링크는 열리지 않는다`() {
            val token = ward.open(yerin)
            val code = ward.invite(yerin)["code"].textValue()

            val renewed = call(POST, "/api/v1/ward/invite/renew", yerin).andExpect(status().isOk).json()

            open(token).andExpect(status().isNotFound)
            find(code).andExpect(status().isNotFound)
            ward.join(token, harin, "김하린").andExpect(status().isNotFound)
            find(renewed["code"].textValue()).andExpect(status().isOk)
            assertThat(ward.invite(yerin)).isEqualTo(renewed)
        }

        @Test
        fun `7일이 지나면 닫히고, 다시 볼 때 새로 만들어 준다`() {
            val token = ward.open(yerin)
            val invite = ward.invite(yerin)
            assertThat(LocalDateTime.parse(invite["expiresAt"].textValue())).isBetween(LocalDateTime.now().plusDays(6), LocalDateTime.now().plusDays(7))
            age("UPDATE wards SET invite_expires_at = :time WHERE hospital = :hospital", LocalDateTime.now().minusMinutes(1))

            open(token).andExpect(status().isNotFound)
            ward.join(token, harin, "김하린").andExpect(status().isNotFound)

            assertThat(ward.invite(yerin)["code"]).isNotEqualTo(invite["code"])
        }

        @Test
        fun `코드를 잇따라 틀리면 잠시 뒤에 하게 한다`() {
            repeat(5) { find("AAAAA$it", harin).andExpect(status().isNotFound) }

            find("AAAAAA", harin).andExpect(status().isTooManyRequests).andExpect(header().exists("Retry-After"))
        }

        @Test
        fun `들어가기 전에 근무표에서 내 이름과 채워질 근무를 본다`() {
            val token = ward.open(yerin)
            findName(token, "김하린").also { assertThat(it["found"].booleanValue()).isFalse() }
            ward.upload(yerin, month, "강예린" to "D D", "김하린" to "D - N").andExpect(status().isOk)
            ward.upload(yerin, month.plusMonths(1), "김하린" to "O").andExpect(status().isOk)

            val found = findName(token, " 김 하린")

            assertThat(found["found"].booleanValue()).isTrue()
            assertThat(found["taken"].booleanValue()).isFalse()
            assertThat(found["months"].map { it["month"].textValue() to it["days"].intValue() })
                .containsExactly("$month" to 2, "${month.plusMonths(1)}" to 1)
            assertThat(findName(token, "강예린")["taken"].booleanValue()).isTrue()
            assertThat(findName(token, "김하랑")["found"].booleanValue()).isFalse()
        }

        @Test
        fun `이름을 하나씩 넣어 보며 누가 있는지 알아낼 수 없다`() {
            val token = ward.open(yerin)
            ward.upload(yerin, month, "김하린" to "D").andExpect(status().isOk)

            repeat(5) { findName(token, "김하$it") }

            call(POST, "/api/v1/wards/open/$token/roster-name", harin, mapOf("name" to "김하린")).andExpect(status().isTooManyRequests)
        }

        private fun open(token: String, userId: Long? = null) = call(GET, "/api/v1/wards/open/$token", userId)

        private fun find(code: String, userId: Long? = null) = call(POST, "/api/v1/wards/find", userId, mapOf("code" to code))

        private fun findName(token: String, name: String): JsonNode =
            call(POST, "/api/v1/wards/open/$token/roster-name", harin, mapOf("name" to name)).andExpect(status().isOk).json()
    }

    @Nested
    @DisplayName("들어가기")
    inner class Join {

        @Test
        fun `확인이 필요 없는 병동이면 바로 들어간다`() {
            val token = ward.open(yerin)

            val joined = ward.join(token, harin, "김하린", visibility = "TODAY").andExpect(status().isOk).json()["ward"]

            assertThat(joined["me"]["name"].textValue()).isEqualTo("김하린")
            assertThat(joined["me"]["visibility"].textValue()).isEqualTo("TODAY")
            assertThat(joined["me"]["owner"].booleanValue()).isFalse()
            assertThat(joined["requests"]).isEmpty()
            assertThat(joined["members"].map { it["name"].textValue() to it["owner"].booleanValue() })
                .containsExactly("강예린" to true, "김하린" to false)
            // 응답을 받지 못해 다시 눌러도 그대로다
            assertThat(ward.join(token, harin, "김하린").andExpect(status().isOk).json()["ward"]).isEqualTo(joined)
        }

        @Test
        fun `확인이 필요한 병동이면 병동을 맡은 사람이 받아야 들어간다`() {
            val token = ward.open(yerin, approvalRequired = true)
            ward.upload(yerin, month, "강예린" to "D", "김하린" to "E").andExpect(status().isOk)

            val asked = ward.join(token, harin, "김하린").andExpect(status().isOk).json()

            assertThat(asked["ward"].isNull).isTrue()
            assertThat(asked["request"]["ownerName"].textValue()).isEqualTo("강예린")
            assertThat(asked["request"]["declined"].booleanValue()).isFalse()

            val request = ward.mine(yerin)["ward"]["requests"].single()
            assertThat(request["name"].textValue()).isEqualTo("김하린")
            assertThat(request["inRoster"].booleanValue()).isTrue()
            assertThat(request["invited"].booleanValue()).isTrue()

            val accepted = accept(yerin, request).andExpect(status().isOk).json()["ward"]
            assertThat(accepted["requests"]).isEmpty()
            assertThat(accepted["members"]).hasSize(2)
            assertThat(ward.mine(harin)["request"].isNull).isTrue()
            assertThat(ward.mine(harin)["ward"]["me"]["inRoster"].booleanValue()).isTrue()
            accept(yerin, request).andExpect(status().isNotFound)
        }

        @Test
        fun `병동을 맡은 사람만 받거나 거절한다`() {
            val token = ward.open(yerin)
            val yujin = createUser("유진").also { ward.join(token, it, "최유진").andExpect(status().isOk) }
            ward.apply(harin, myName = "김하린").andExpect(status().isOk)
            val request = ward.mine(yerin)["ward"]["requests"].single()

            assertThat(ward.mine(yujin)["ward"]["requests"]).isEmpty()
            accept(yujin, request).andExpect(status().isForbidden)
            decline(yujin, request).andExpect(status().isForbidden)
        }

        @Test
        fun `거절된 사람은 이름을 고쳐 다시 요청할 수 있지만, 그 뒤로는 늘 확인을 거친다`() {
            val token = ward.open(yerin)
            ward.apply(harin, myName = "김아린").andExpect(status().isOk)
            repeat(2) { decline(yerin, ward.mine(yerin)["ward"]["requests"].firstOrNull() ?: return@repeat).andExpect(status().isNoContent) }

            assertThat(ward.mine(harin)["request"]["declined"].booleanValue()).isTrue()
            assertThat(ward.mine(yerin)["ward"]["requests"]).isEmpty()

            val asked = ward.join(token, harin, "김하린").andExpect(status().isOk).json()
            assertThat(asked["ward"].isNull).isTrue()
            assertThat(asked["request"]["declined"].booleanValue()).isFalse()
            assertThat(ward.mine(yerin)["ward"]["requests"].single()["name"].textValue()).isEqualTo("김하린")
        }

        @Test
        fun `초대 없이 병동 이름으로 요청하면 병동 사람의 이름을 알려 주지 않는다`() {
            ward.open(yerin)

            val asked = ward.apply(harin, name = "72 병동").andExpect(status().isOk).json()["request"]

            assertThat(asked["name"].textValue()).isEqualTo("72병동")
            assertThat(asked["ownerName"].isNull).isTrue()
            assertThat(ward.mine(yerin)["ward"]["requests"].single()["invited"].booleanValue()).isFalse()
            ward.apply(harin, name = "없는병동").andExpect(status().isNotFound)
        }

        @Test
        fun `다른 병동에 요청하면 앞의 요청은 거두고, 스스로 거둘 수도 있다`() {
            ward.open(yerin)
            val yujin = createUser("유진")
            ward.create(yujin, name = "71병동", myName = "최유진").andExpect(status().isCreated)

            ward.apply(harin, name = "72병동").andExpect(status().isOk)
            ward.apply(harin, name = "71병동").andExpect(status().isOk)
            assertThat(ward.mine(yerin)["ward"]["requests"]).isEmpty()
            assertThat(ward.mine(yujin)["ward"]["requests"]).hasSize(1)

            repeat(2) { call(DELETE, "/api/v1/ward/request", harin).andExpect(status().isNoContent) }
            assertThat(ward.mine(yujin)["ward"]["requests"]).isEmpty()
            assertThat(ward.mine(harin)["request"].isNull).isTrue()
        }

        @Test
        fun `한 사람은 한 병동에만 들어간다`() {
            val token = ward.open(yerin)
            val yujin = createUser("유진")
            ward.create(yujin, name = "71병동", myName = "최유진").andExpect(status().isCreated)

            ward.join(token, yujin, "최유진").andExpect(status().isConflict)
            ward.apply(yujin, name = "72병동").andExpect(status().isConflict)
        }

        @Test
        fun `근무표의 한 이름으로 두 사람이 들어오지 못한다`() {
            val token = ward.open(yerin)
            ward.upload(yerin, month, "강예린" to "D", "김하린" to "E").andExpect(status().isOk)
            ward.join(token, harin, "김하린").andExpect(status().isOk)
            val another = createUser("다른사람")

            ward.join(token, another, "김하린").andExpect(status().isConflict)

            assertThat(ward.mine(another)["ward"].isNull).isTrue()
        }

        @Test
        fun `병동을 맡은 사람이 탈퇴하면 먼저 들어온 사람이 맡고, 모두 탈퇴한 병동은 없는 병동이다`() {
            val token = ward.open(yerin)
            ward.join(token, harin, "김하린").andExpect(status().isOk)

            withdraw(yerin)
            assertThat(ward.mine(harin)["ward"]["me"]["owner"].booleanValue()).isTrue()

            withdraw(harin)
            call(GET, "/api/v1/wards/open/$token", null).andExpect(status().isNotFound)
            ward.join(token, createUser(), "최유진").andExpect(status().isNotFound)
        }

        @Test
        fun `규칙은 병동을 맡은 사람만 바꾼다`() {
            val token = ward.open(yerin)
            ward.join(token, harin, "김하린").andExpect(status().isOk)
            val rules = mapOf("approvalRequired" to true, "openUpload" to false)

            call(PUT, "/api/v1/ward/rules", harin, rules).andExpect(status().isForbidden)
            call(PUT, "/api/v1/ward/rules", yerin, rules).andExpect(status().isOk)

            val seen = ward.mine(harin)["ward"]
            assertThat(seen["approvalRequired"].booleanValue()).isTrue()
            assertThat(seen["openUpload"].booleanValue()).isFalse()
            assertThat(seen["me"]["canUpload"].booleanValue()).isFalse()
        }

        private fun accept(userId: Long, request: JsonNode) = call(POST, "/api/v1/ward/requests/${request["id"]}/accept", userId)

        private fun decline(userId: Long, request: JsonNode): ResultActions = call(DELETE, "/api/v1/ward/requests/${request["id"]}", userId)

        private fun withdraw(userId: Long) = call(DELETE, "/api/v1/users", userId).andExpect(status().isNoContent)
    }

    private fun age(sql: String, time: LocalDateTime) = transactionTemplate.executeWithoutResult {
        entityManager.createNativeQuery(sql).setParameter("time", time).setParameter("hospital", ward.hospital).executeUpdate()
    }
}
