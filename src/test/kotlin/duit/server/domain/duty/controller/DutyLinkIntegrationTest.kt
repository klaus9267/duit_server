package duit.server.domain.duty.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.duty.service.DutyLinkService
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("/api/v1/duty-link - 앱 없이 보는 근무 링크")
class DutyLinkIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var dutyLinkService: DutyLinkService

    private var me: Long = 0

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        call(PUT, "/api/v1/my-profile", me, mapOf("name" to "강채린"))
    }

    @Test
    fun `열지 않은 링크는 주소가 없고, 지난 근무를 숨기고 자는 시간을 보이는 것이 처음 값이다`() {
        val link = getLink()

        assertThat(link["url"].isNull).isTrue()
        assertThat(link["hidesPast"].booleanValue()).isTrue()
        assertThat(link["showsSleep"].booleanValue()).isTrue()
    }

    @Test
    fun `링크를 열면 로그인하지 않아도 근무가 보인다`() {
        val today = LocalDate.now()
        createDuties(me, today to "D", today.plusDays(1) to "sk")

        val opened = call(GET, "$LINK/open/${openLink().token()}", null).andExpect(status().isOk).json()

        assertThat(opened["ownerName"].textValue()).isEqualTo("강채린")
        assertThat(opened["duties"].map { it["kind"].textValue() to it["name"].asText() })
            .containsExactly("DAY" to "데이", "LEAVE" to "null")
    }

    @Test
    fun `이번 달과 다음 달만 보이고, 지난 근무와 자는 시간은 고른 대로 보인다`() {
        createDuties(
            me, LocalDate.of(2026, 11, 30) to "E", LocalDate.of(2026, 12, 1) to "D", LocalDate.of(2026, 12, 14) to "N",
            LocalDate.of(2027, 1, 31) to "D", LocalDate.of(2027, 2, 1) to "D",
        )
        val token = openLink(hidesPast = true, showsSleep = true).token()
        val today = LocalDate.of(2026, 12, 15)

        val fromToday = dutyLinkService.read(token, today)
        assertThat(fromToday.from to fromToday.to).isEqualTo(today to LocalDate.of(2027, 1, 31))
        assertThat(fromToday.duties.flatMap { it.dates }).containsExactly(LocalDate.of(2027, 1, 31))
        assertThat(fromToday.sleeps.single().dates).containsExactly(today)

        assertThat(openLink(hidesPast = false, showsSleep = false).token()).isEqualTo(token)
        val wholeMonth = dutyLinkService.read(token, today)
        assertThat(wholeMonth.from).isEqualTo(LocalDate.of(2026, 12, 1))
        assertThat(wholeMonth.duties.flatMap { it.dates })
            .containsExactlyInAnyOrder(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 14), LocalDate.of(2027, 1, 31))
        assertThat(wholeMonth.sleeps).isEmpty()
    }

    @Test
    fun `닫은 링크는 열리지 않고, 다시 열면 새 주소가 된다`() {
        val token = openLink().token()

        repeat(2) { call(DELETE, LINK, me).andExpect(status().isNoContent) }

        assertThat(getLink()["url"].isNull).isTrue()
        call(GET, "$LINK/open/$token", me).andExpect(status().isNotFound)
        assertThat(openLink().token()).isNotEqualTo(token)
        call(GET, "$LINK/open/$token", me).andExpect(status().isNotFound)
    }

    @Test
    fun `로그인하지 않으면 링크를 열거나 닫을 수 없다`() {
        call(GET, LINK, null).andExpect(status().isUnauthorized)
        call(PUT, LINK, null, OPTIONS).andExpect(status().isUnauthorized)
        call(DELETE, LINK, null).andExpect(status().isUnauthorized)
    }

    private fun getLink(): JsonNode = call(GET, LINK, me).andExpect(status().isOk).json()

    private fun openLink(hidesPast: Boolean = true, showsSleep: Boolean = true): JsonNode =
        call(PUT, LINK, me, OPTIONS + mapOf("hidesPast" to hidesPast, "showsSleep" to showsSleep)).andExpect(status().isOk).json()

    private fun JsonNode.token(): String = this["url"].textValue().substringAfterLast("/d/")

    companion object {
        private const val LINK = "/api/v1/duty-link"
        private val OPTIONS = mapOf("hidesPast" to true, "showsSleep" to true)
    }
}
