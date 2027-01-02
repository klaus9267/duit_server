package duit.server.domain.admin.service

import duit.server.domain.admin.repository.BannedIpRepository
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post

@DisplayName("관리자 로그인 실패 (MySQL)")
class AdminLoginFailureMySqlTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var bannedIpRepository: BannedIpRepository

    @AfterEach
    fun deleteFailures() = transactionTemplate.executeWithoutResult { bannedIpRepository.deleteAllInBatch() }

    private fun failLogin(ip: String): Int =
        mockMvc.perform(
            post("/api/v1/admin/auth/login")
                .header("X-Forwarded-For", ip)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"adminId":"nobody","password":"wrong"}""")
        ).andReturn().response.status

    @Test
    fun `커넥션 풀보다 많은 실패가 겹쳐도 모두 400 을 받고 실패로 남는다`() {
        val addresses = (1..20).map { "198.51.100.$it" }

        val statuses = concurrently(addresses.size) { failLogin(addresses[it]) }.map { it.getOrThrow() }

        assertThat(statuses).containsOnly(400)
        assertThat(bannedIpRepository.findAll().associate { it.ipAddress to it.failureCount }).isEqualTo(addresses.associateWith { 1 })
    }

    @Test
    fun `한 주소의 실패가 겹쳐도 빠짐없이 세고 막는다`() {
        val ip = "203.0.113.9"

        val statuses = concurrently(12) { failLogin(ip) }.map { it.getOrThrow() }

        // 막히기 전에 확인을 지나간 요청은 400, 그 뒤는 409
        assertThat(statuses).isSubsetOf(400, 409)
        val recorded = bannedIpRepository.findByIpAddress(ip)!!
        assertThat(recorded.failureCount).isEqualTo(statuses.count { it == 400 })
        assertThat(recorded.isBanned).isTrue()
    }
}
