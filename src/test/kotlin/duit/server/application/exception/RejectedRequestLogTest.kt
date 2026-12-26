package duit.server.application.exception

import duit.server.support.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@ExtendWith(OutputCaptureExtension::class)
@DisplayName("거절한 요청의 로그")
class RejectedRequestLogTest : IntegrationTestSupport() {

    @Test
    fun `검증에 걸린 값은 남기지 않고 어느 칸이 왜 걸렸는지만 남긴다`(output: CapturedOutput) {
        val secret = "비밀글".repeat(20)

        mockMvc.perform(
            put("/api/v1/admin/holidays/2026-10-02").header("Authorization", "Bearer test-service-key")
                .contentType(MediaType.APPLICATION_JSON).content("""{"name":"$secret"}""")
        ).andExpect(status().isBadRequest)

        assertThat(output.all).contains("name: 공휴일 이름은 50자까지입니다").doesNotContain("비밀글")
    }

    @Test
    fun `읽을 수 없는 본문의 글은 남기지 않고 어느 칸인지만 남긴다`(output: CapturedOutput) {
        listOf("""{"sentAt":"비밀글"}""", """{"sentAt":1,"changes":비밀글}""").forEach {
            mockMvc.perform(
                post("/api/v1/sync").header("Authorization", authHeader(1)).contentType(MediaType.APPLICATION_JSON).content(it)
            ).andExpect(status().isBadRequest)
        }

        assertThat(output.all).contains("InvalidFormatException sentAt", "JsonParseException").doesNotContain("비밀글")
    }
}
