package duit.server.application.exception

import duit.server.support.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@ExtendWith(OutputCaptureExtension::class)
@DisplayName("보낸 형식이나 받겠다는 형식이 맞지 않는 요청")
class MediaTypeMismatchTest : IntegrationTestSupport() {

    @Test
    fun `읽을 수 없는 형식으로 보내면 415, 서버 오류로 남기지 않는다`(output: CapturedOutput) {
        mockMvc.perform(
            post("/api/v1/sync").header("Authorization", authHeader(1)).contentType(MediaType.TEXT_PLAIN).content("{}")
        ).andExpect(status().isUnsupportedMediaType).andExpectJsonError("UNSUPPORTED_MEDIA_TYPE", path = "/api/v1/sync")

        assertThat(output.all).contains("Client error: /api/v1/sync").doesNotContain("Server error")
    }

    @Test
    fun `줄 수 없는 형식을 달라고 하면 406, 서버 오류로 남기지 않는다`(output: CapturedOutput) {
        listOf("/api/v1/holidays" to "image/webp", "/api/v1/my-images/${"ab".repeat(32)}" to "text/plain").forEach { (path, accept) ->
            mockMvc.perform(get(path).header("Authorization", authHeader(1)).header("Accept", accept))
                .andExpect(status().isNotAcceptable).andExpectJsonError("NOT_ACCEPTABLE", path)
        }

        assertThat(output.all).contains("Client error: /api/v1/holidays").doesNotContain("Server error")
    }

    @Test
    fun `그림이나 SSE 를 받겠다고 한 요청에도 오류는 JSON 으로 알린다`() {
        val image = "/api/v1/my-images/${"ab".repeat(32)}"
        mockMvc.perform(get(image).header("Authorization", authHeader(1)).header("Accept", "image/webp"))
            .andExpect(status().isNotFound).andExpectJsonError("NOT_FOUND", path = image)

        val stream = "/api/v1/assistant/messages"
        mockMvc.perform(
            post(stream).header("Authorization", authHeader(1)).accept(MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON).content("{")
        ).andExpect(status().isBadRequest).andExpectJsonError("INVALID_REQUEST", path = stream)
    }

    private fun ResultActions.andExpectJsonError(code: String, path: String) {
        andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.message").isNotEmpty)
            .andExpect(jsonPath("$.path").value(path))
    }
}
