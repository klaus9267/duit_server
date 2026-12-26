package duit.server.application.exception

import duit.server.domain.common.link.RandomTokens
import duit.server.support.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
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

    @Test
    fun `주소에 든 긴 값은 남기지 않고, 앱에는 보낸 주소를 그대로 돌려준다`(output: CapturedOutput) {
        val hash = "a1".repeat(32)

        mockMvc.perform(get("/api/v1/my-images/$hash").header("Authorization", authHeader(1)))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.path").value("/api/v1/my-images/$hash"))

        assertThat(output.all).contains("Not found: /api/v1/my-images/***").doesNotContain(hash)
    }

    @Test
    fun `초대 번호도 남기지 않고, 이름이 긴 API 는 그대로 남긴다`(output: CapturedOutput) {
        val token = RandomTokens.next()

        listOf("wards/open/$token", "there-is-no-such-long-name").forEach {
            mockMvc.perform(get("/api/v1/$it").header("Authorization", authHeader(1))).andExpect(status().isNotFound)
        }

        assertThat(output.all)
            .contains("Not found: /api/v1/wards/open/***", "Not found: /api/v1/there-is-no-such-long-name")
            .doesNotContain(token)
    }
}
