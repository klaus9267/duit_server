package duit.server.domain.event.controller

import duit.server.domain.admin.entity.Admin
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.everyItem
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("승인 대기 행사 조회와 API 키 통합 테스트")
class EventPendingAccessIntegrationTest : IntegrationTestSupport() {

    private lateinit var pendingEvent: Event
    private lateinit var activeEvent: Event
    private lateinit var normalUser: User
    private lateinit var adminUser: User
    private lateinit var admin: Admin

    private val apiKeyHeader = "Bearer test-service-key"

    @BeforeEach
    fun setUp() {
        val host = TestFixtures.host(name = "승인 대기 테스트 주최")
        entityManager.persist(host)

        pendingEvent = TestFixtures.event(title = "승인 대기 행사", host = host)
        activeEvent = TestFixtures.event(
            title = "공개 행사",
            host = host,
            status = EventStatus.RECRUITING,
            statusGroup = EventStatusGroup.ACTIVE,
        )
        entityManager.persist(pendingEvent)
        entityManager.persist(activeEvent)

        normalUser = TestFixtures.user(nickname = "일반사용자", providerId = "pending-normal")
        adminUser = TestFixtures.user(nickname = "관리자사용자", providerId = "pending-admin")
        entityManager.persist(normalUser)
        entityManager.persist(adminUser)
        admin = TestFixtures.admin(user = adminUser, adminId = "pending-admin")
        entityManager.persist(admin)

        entityManager.flush()
        entityManager.clear()
    }

    @Nested
    @DisplayName("GET /api/v2/events?statusGroup=PENDING")
    inner class PendingList {

        @Test
        fun `비로그인은 401`() {
            mockMvc.perform(get("/api/v2/events").param("statusGroup", "PENDING"))
                .andExpect(status().isUnauthorized)
        }

        @Test
        fun `status=PENDING 도 비로그인은 401`() {
            mockMvc.perform(get("/api/v2/events").param("status", "PENDING"))
                .andExpect(status().isUnauthorized)
        }

        @Test
        fun `일반 사용자는 403`() {
            mockMvc.perform(
                get("/api/v2/events").param("statusGroup", "PENDING")
                    .header(HttpHeaders.AUTHORIZATION, authHeader(normalUser.id!!))
            )
                .andExpect(status().isForbidden)
        }

        @Test
        fun `관리자는 승인 대기 행사를 본다`() {
            mockMvc.perform(
                get("/api/v2/events").param("statusGroup", "PENDING")
                    .header(HttpHeaders.AUTHORIZATION, adminAuthHeader(adminUser.id!!))
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[*].eventStatusGroup").value(everyItem(equalTo("PENDING"))))
        }

        @Test
        fun `API 키로도 승인 대기 행사를 본다`() {
            mockMvc.perform(
                get("/api/v2/events").param("statusGroup", "PENDING")
                    .header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[0].id").value(pendingEvent.id!!))
        }

        @Test
        fun `등록되지 않은 키는 비로그인과 같다`() {
            mockMvc.perform(
                get("/api/v2/events").param("statusGroup", "PENDING")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer unknown-key")
            )
                .andExpect(status().isUnauthorized)
        }

        @Test
        fun `공개 목록은 비로그인도 그대로 본다`() {
            mockMvc.perform(get("/api/v2/events"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].eventStatusGroup").value(everyItem(equalTo("ACTIVE"))))
        }
    }

    @Nested
    @DisplayName("GET /api/v2/events/{eventId}")
    inner class Detail {

        @Test
        fun `승인 대기 행사는 비로그인에 404`() {
            mockMvc.perform(get("/api/v2/events/{id}", pendingEvent.id))
                .andExpect(status().isNotFound)
        }

        @Test
        fun `승인 대기 행사는 일반 사용자에게 404`() {
            mockMvc.perform(
                get("/api/v2/events/{id}", pendingEvent.id)
                    .header(HttpHeaders.AUTHORIZATION, authHeader(normalUser.id!!))
            )
                .andExpect(status().isNotFound)
        }

        @Test
        fun `승인 대기 행사는 관리자에게 보인다`() {
            mockMvc.perform(
                get("/api/v2/events/{id}", pendingEvent.id)
                    .header(HttpHeaders.AUTHORIZATION, adminAuthHeader(adminUser.id!!))
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.eventStatus").value("PENDING"))
        }

        @Test
        fun `승인 대기 행사는 API 키로 보인다`() {
            mockMvc.perform(
                get("/api/v2/events/{id}", pendingEvent.id)
                    .header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.id").value(pendingEvent.id!!))
        }

        @Test
        fun `공개 행사는 비로그인도 본다`() {
            mockMvc.perform(get("/api/v2/events/{id}", activeEvent.id))
                .andExpect(status().isOk)
        }
    }

    @Nested
    @DisplayName("API 키로 쓸 수 있는 기능")
    inner class ApiKeyScope {

        @Test
        fun `행사 승인은 API 키로 할 수 있다`() {
            mockMvc.perform(
                patch("/api/v1/events/{id}/approve", pendingEvent.id)
                    .header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
            )
                .andExpect(status().isNoContent)

            entityManager.flush()
            entityManager.clear()
            assertEquals(
                EventStatusGroup.ACTIVE,
                entityManager.find(Event::class.java, pendingEvent.id).statusGroup,
            )
        }

        @Test
        fun `회원 목록은 API 키로 볼 수 없다`() {
            mockMvc.perform(get("/api/v1/users").header(HttpHeaders.AUTHORIZATION, apiKeyHeader))
                .andExpect(status().isForbidden)
        }

        @Test
        fun `관리자 해제는 API 키로 할 수 없다`() {
            mockMvc.perform(
                delete("/api/v1/admins/{id}", admin.id)
                    .header(HttpHeaders.AUTHORIZATION, apiKeyHeader)
            )
                .andExpect(status().isForbidden)
        }

        @Test
        fun `사용자 본인 정보는 API 키로 볼 수 없다`() {
            mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, apiKeyHeader))
                .andExpect(status().isForbidden)
        }
    }
}
