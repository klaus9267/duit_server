package duit.server.application.config

import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("본문 크기 한도")
class RequestBodyLimitIntegrationTest : IntegrationTestSupport() {

    private val tooLong = "a".repeat(RequestBodyLimitConfig.DEFAULT_MAX_BYTES)

    @Test
    fun `로그인 없이 보내는 주소도 본문이 너무 크면 끝까지 읽지 않고 413`() {
        listOf("/api/v1/auth/social", "/api/v1/admin/auth/login", "/api/v1/wards/find").forEach { path ->
            mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("""{"unknown":"$tooLong"}"""))
                .andExpect(status().isPayloadTooLarge)
                .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
        }
    }

    @Test
    fun `그림을 함께 보내는 주소는 따로 정한 한도를 쓴다`() {
        val host = TestFixtures.host(name = "큰 그림 주최").also(entityManager::persist)
        entityManager.flush()
        val event = mapOf(
            "title" to "큰 그림 행사", "startAt" to "2026-06-01T09:00:00", "uri" to "https://example.com",
            "eventTypeCode" to "CONFERENCE", "hostId" to host.id,
        )

        mockMvc.perform(
            multipart("/api/v1/events")
                .file(MockMultipartFile("data", "", "application/json", objectMapper.writeValueAsBytes(event)))
                .file(MockMultipartFile("eventThumbnail", "a.png", "image/png", TestFixtures.PNG_BYTES + ByteArray(2 * 1024 * 1024)))
                .header("X-Forwarded-For", "203.0.113.73")
        ).andExpect(status().isCreated)
    }
}
