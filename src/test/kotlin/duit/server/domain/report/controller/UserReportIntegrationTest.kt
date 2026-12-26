package duit.server.domain.report.controller

import com.fasterxml.jackson.databind.JsonNode
import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.report.entity.UserReportStatus
import duit.server.domain.report.service.UserReportNotices
import duit.server.domain.user.entity.User
import duit.server.support.CommittedIntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PATCH
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("/api/v1/user-reports - 사람 신고")
class UserReportIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean(relaxed = true)
    private lateinit var userReportNotices: UserReportNotices

    private var me: Long = 0
    private var other: Long = 0
    private var admin: Long = 0

    @BeforeEach
    fun setUp() {
        me = createUser("나")
        other = createUser("상대")
        admin = createUser("관리자")
        transactionTemplate.executeWithoutResult {
            entityManager.persist(TestFixtures.admin(user = entityManager.find(User::class.java, admin), adminId = "report-admin-$admin"))
        }
        call(PUT, PROFILE, other, mapOf("name" to "불쾌한 이름"))
    }

    @Test
    fun `신고하면 차단도 함께 되고 운영자에게 알린다`() {
        val reportId = report()

        assertThat(call(GET, "/api/v1/friends", me).json()).isEmpty()
        assertThat(call(GET, "/api/v1/user-blocks", me).json()).hasSize(1)
        verify(exactly = 1) { userReportNotices.received(match { it.id == reportId }) }
    }

    @Test
    fun `관리자는 신고할 때 보인 이름과 지금 이름을 함께 본다`() {
        val reportId = report()
        call(PUT, PROFILE, other, mapOf("name" to "바꾼 이름"))

        val report = reports().single { it["id"].longValue() == reportId }

        assertThat(report["reportedName"].textValue()).isEqualTo("불쾌한 이름")
        assertThat(report["currentName"].textValue()).isEqualTo("바꾼 이름")
        assertThat(report["reportedCount"].intValue()).isEqualTo(1)
        assertThat(report["reporterUserId"].longValue()).isEqualTo(me)
        assertThat(report["reason"].textValue()).isEqualTo("OFFENSIVE_PROFILE")
    }

    @Test
    fun `처리하면서 이름을 지울 수 있고, 처리한 신고는 다시 처리하지 않는다`() {
        val reportId = report()

        handle(reportId, "RECEIVED").andExpect(status().isBadRequest)
        handle(reportId, "ACTION_TAKEN", resetName = true).andExpect(status().isNoContent)
        handle(reportId, "NO_VIOLATION").andExpect(status().isConflict)
        verify(exactly = 1) { userReportNotices.handled(match { it.status == UserReportStatus.ACTION_TAKEN }) }

        assertThat(call(GET, PROFILE, other).json()["name"].textValue()).isEqualTo("이름 없음")
        assertThat(reports("RECEIVED").map { it["id"].longValue() }).doesNotContain(reportId)
        assertThat(reports("ACTION_TAKEN").single { it["id"].longValue() == reportId }["handledAt"].isNull).isFalse()
    }

    @Test
    fun `신고한 사람이 탈퇴해도 신고는 남는다`() {
        val reportId = report()

        call(HttpMethod.DELETE, "/api/v1/users", me).andExpect(status().isNoContent)

        assertThat(reports().single { it["id"].longValue() == reportId }["reporterUserId"].isNull).isTrue()
        handle(reportId, "NO_VIOLATION").andExpect(status().isNoContent)
    }

    @Test
    fun `관리자가 아니면 신고를 볼 수 없다`() {
        call(GET, ADMIN, me).andExpect(status().isForbidden)
    }

    /** @return 신고 번호 */
    private fun report(): Long {
        val (friendId, _) = createFriendship(me, other)
        call(POST, "/api/v1/user-reports", me, mapOf("person" to mapOf("friendId" to friendId), "reason" to "OFFENSIVE_PROFILE"))
            .andExpect(status().isNoContent)
        return reports("RECEIVED").first()["id"].longValue()
    }

    private fun reports(status: String? = null): JsonNode =
        asAdmin(GET, ADMIN + status?.let { "?status=$it" }.orEmpty()).andExpect(status().isOk).json()["content"]

    private fun handle(reportId: Long, result: String, resetName: Boolean = false): ResultActions =
        asAdmin(PATCH, "$ADMIN/$reportId", mapOf("result" to result, "resetName" to resetName))

    private fun asAdmin(method: HttpMethod, path: String, body: Any? = null): ResultActions = mockMvc.perform(
        request(method, path).header("Authorization", adminAuthHeader(admin)).apply {
            body?.let { contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(it)) }
        }
    )

    companion object {
        private const val PROFILE = "/api/v1/my-profile"
        private const val ADMIN = "/api/v1/admin/user-reports"
    }
}
