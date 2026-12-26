package duit.server.domain.profile.controller

import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpMethod.GET
import org.springframework.http.HttpMethod.PUT
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("/api/v1/my-profile - 보이는 이름")
class MyProfileIntegrationTest : CommittedIntegrationTestSupport() {

    @Test
    fun `정하지 않았으면 닉네임이 보이고, 정하면 그 이름이 보인다`() {
        val userId = createUser("듀잇회원")

        val before = call(GET, PATH, userId).json()
        assertThat(before["name"].textValue()).startsWith("듀잇회원-")
        assertThat(before["chosen"].booleanValue()).isFalse()

        val saved = call(PUT, PATH, userId, mapOf("name" to " 강\u200B채린\n")).andExpect(status().isOk).json()
        assertThat(saved["name"].textValue()).isEqualTo("강채린")
        assertThat(call(GET, PATH, userId).json()).isEqualTo(saved)
        assertThat(saved["chosen"].booleanValue()).isTrue()
    }

    @Test
    fun `다른 사람과 같은 이름이어도 된다`() {
        repeat(2) { call(PUT, PATH, createUser(), mapOf("name" to "김민지")).andExpect(status().isOk) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   ", "\u3164", "스무 자를 넘기는 이름은 목록에서 줄여야 해서 받지 않는다"])
    fun `빈 이름과 너무 긴 이름은 400`(name: String) {
        call(PUT, PATH, createUser(), mapOf("name" to name)).andExpect(status().isBadRequest)
    }

    companion object {
        private const val PATH = "/api/v1/my-profile"
    }
}
