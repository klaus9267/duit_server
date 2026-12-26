package duit.server.domain.holiday

import duit.server.domain.holiday.entity.Holiday
import duit.server.support.IntegrationTestSupport
import org.hamcrest.Matchers.contains
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("공휴일")
class HolidayIntegrationTest : IntegrationTestSupport() {

    @BeforeEach
    fun setUp() {
        entityManager.persist(Holiday(LocalDate.of(2026, 12, 25), "성탄절"))
        entityManager.persist(Holiday(LocalDate.of(2026, 1, 1), "신정"))
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `로그인하지 않아도 날짜순으로 모두 준다`() {
        holidays()
            .andExpect(jsonPath("$[*].date", contains("2026-01-01", "2026-12-25")))
            .andExpect(jsonPath("$[*].name", contains("신정", "성탄절")))
    }

    @Test
    fun `운영 도구가 임시공휴일을 더하고, 이름을 바꾸고, 지운다`() {
        save("2026-10-02", "임시공휴일").andExpect(status().isOk)
        save("2026-01-01", "새해 첫날").andExpect(status().isOk)
        entityManager.flush()
        holidays().andExpect(jsonPath("$[*].name", contains("새해 첫날", "임시공휴일", "성탄절")))

        remove("2026-10-02").andExpect(status().isNoContent)
        entityManager.flush()
        holidays().andExpect(jsonPath("$[*].name", contains("새해 첫날", "성탄절")))
        remove("2026-10-02").andExpect(status().isNotFound)
    }

    @Test
    fun `이름이 비었거나 날짜가 아니면 400`() {
        save("2026-10-02", " ").andExpect(status().isBadRequest)
        save("2026-13-01", "임시공휴일").andExpect(status().isBadRequest)
    }

    private fun holidays(): ResultActions = mockMvc.perform(get("/api/v1/holidays")).andExpect(status().isOk)

    private fun save(date: String, name: String): ResultActions = mockMvc.perform(
        put("/api/v1/admin/holidays/$date").header("Authorization", SERVICE_KEY)
            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(mapOf("name" to name)))
    )

    private fun remove(date: String): ResultActions =
        mockMvc.perform(delete("/api/v1/admin/holidays/$date").header("Authorization", SERVICE_KEY))

    companion object {
        private const val SERVICE_KEY = "Bearer test-service-key"
    }
}
