package duit.server.domain.plus.controller

import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpMethod
import org.springframework.http.HttpMethod.DELETE
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.POST
import org.springframework.http.HttpMethod.PUT
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("듀잇 플러스 API")
class PlusIntegrationTest : IntegrationTestSupport() {

    private lateinit var user: User

    @BeforeEach
    fun setUp() {
        user = TestFixtures.user().also(entityManager::persist)
    }

    @Test
    fun `구독하지 않은 회원에게는 무료로 쓸 수 있는 만큼을 준다`() {
        call(GET, "/api/v1/plus", user.id)
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.plus").value(false))
            .andExpect(jsonPath("$.itemSlots").value(10))
            .andExpect(jsonPath("$.dailyQuestions").value(30))
            .andExpect(jsonPath("$.subscription").isEmpty)
        call(GET, "/api/v1/plus", userId = null).andExpect(status().isUnauthorized)
    }

    @Test
    fun `무료와 플러스의 차이는 로그인하지 않아도 보고, 키가 없는 스토어의 상품은 주지 않는다`() {
        val plans = call(GET, "/api/v1/plus/plans", userId = null).andExpect(status().isOk).json()

        assertThat(plans).isEqualTo(
            objectMapper.readTree("""{"free":{"itemSlots":10,"dailyQuestions":30},"plus":{"itemSlots":100,"dailyQuestions":60},"products":[]}""")
        )
    }

    @Test
    fun `키가 없는 스토어에서 산 것은 아직 받지 않는다`() {
        listOf("APPLE", "GOOGLE").forEach {
            call(POST, "/api/v1/plus/purchases", user.id, mapOf("store" to it, "verificationData" to "x".repeat(40)))
                .andExpect(status().isServiceUnavailable)
                .andExpect(jsonPath("$.code").value("FEATURE_NOT_READY"))
        }
    }

    @Test
    fun `구매를 알리는 값이 이상하면 400 이다`() {
        listOf(
            mapOf("store" to "GIFT", "verificationData" to "x"),
            mapOf("store" to "OTHER", "verificationData" to "x"),
            mapOf("store" to "APPLE", "verificationData" to " "),
            mapOf("store" to "APPLE", "verificationData" to "x".repeat(20_001)),
            mapOf("store" to "APPLE"),
        ).forEach { call(POST, "/api/v1/plus/purchases", user.id, it).andExpect(status().isBadRequest) }
    }

    @Nested
    @DisplayName("스토어의 알림")
    inner class NotificationTests {

        @ParameterizedTest
        @ValueSource(strings = ["app-store", "google-play"])
        fun `읽을 수 없는 알림도 받은 것으로 하고, 너무 크면 받지 않는다`(store: String) {
            listOf("{}", "not json", """{"signedPayload":"a.b.c"}""", """{"message":{"data":"???"}}""").forEach {
                notify(store, it).andExpect(status().isNoContent)
            }
            notify(store, "x".repeat(65_000 + 1_000)).andExpect(status().isPayloadTooLarge)
        }
    }

    @Nested
    @DisplayName("운영자가 주는 플러스")
    inner class GiftTests {
        private val lastDay = LocalDate.now().plusDays(10)
        private lateinit var admin: User

        @BeforeEach
        fun createAdmin() {
            admin = TestFixtures.user(nickname = "관리자", providerId = "admin").also(entityManager::persist)
            entityManager.persist(TestFixtures.admin(admin))
        }

        @Test
        fun `준 날까지 쓰고, 다시 주면 기간을 바꾸고, 거두면 바로 끝난다`() {
            callAsAdmin(PUT, "/api/v1/admin/plus/gifts/${user.id}", mapOf("until" to lastDay))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.plus").value(true))
            callAsAdmin(PUT, "/api/v1/admin/plus/gifts/${user.id}", mapOf("until" to lastDay.plusDays(1))).andExpect(status().isOk)

            call(GET, "/api/v1/plus", user.id)
                .andExpect(jsonPath("$.itemSlots").value(100))
                .andExpect(jsonPath("$.subscription.store").value("GIFT"))
                .andExpect(jsonPath("$.subscription.autoRenews").value(false))
                .andExpect(jsonPath("$.subscription.expiresAt").value("${lastDay.plusDays(2)}T00:00:00"))
            callAsAdmin(GET, "/api/v1/admin/plus/users/${user.id}").andExpect(jsonPath("$.subscription.store").value("GIFT"))

            repeat(2) { callAsAdmin(DELETE, "/api/v1/admin/plus/gifts/${user.id}").andExpect(status().isNoContent) }
            call(GET, "/api/v1/plus", user.id).andExpect(jsonPath("$.plus").value(false)).andExpect(jsonPath("$.subscription").isEmpty)
        }

        @Test
        fun `지난 날이나 없는 회원에게는 줄 수 없고, 관리자가 아니면 부를 수 없다`() {
            callAsAdmin(PUT, "/api/v1/admin/plus/gifts/${user.id}", mapOf("until" to LocalDate.now().minusDays(1))).andExpect(status().isBadRequest)
            callAsAdmin(PUT, "/api/v1/admin/plus/gifts/999999", mapOf("until" to lastDay)).andExpect(status().isNotFound)
            call(PUT, "/api/v1/admin/plus/gifts/${user.id}", admin.id, mapOf("until" to lastDay)).andExpect(status().isForbidden)
            call(GET, "/api/v1/admin/plus/users/${user.id}", user.id).andExpect(status().isForbidden)
        }

        private fun callAsAdmin(method: HttpMethod, path: String, body: Any? = null): ResultActions = mockMvc.perform(
            request(method, path).header("Authorization", adminAuthHeader(admin.id!!)).apply {
                body?.let { contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(it)) }
            }
        )
    }

    private fun notify(store: String, body: String): ResultActions =
        mockMvc.perform(post("/api/v1/webhooks/$store").contentType(MediaType.APPLICATION_JSON).content(body))
}
