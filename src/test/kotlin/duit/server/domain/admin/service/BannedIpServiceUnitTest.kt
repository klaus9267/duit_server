package duit.server.domain.admin.service

import duit.server.domain.admin.entity.BannedIp
import duit.server.domain.admin.repository.BannedIpRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("BannedIpService 단위 테스트")
class BannedIpServiceUnitTest {

    private val ip = "10.0.0.1"
    private lateinit var bannedIpRepository: BannedIpRepository
    private lateinit var bannedIpService: BannedIpService

    @BeforeEach
    fun setUp() {
        bannedIpRepository = mockk()
        every { bannedIpRepository.insertIfAbsent(ip, any()) } returns Unit
        bannedIpService = BannedIpService(bannedIpRepository)
    }

    @Nested
    @DisplayName("handleLoginFailure")
    inner class HandleLoginFailureTests {

        @Test
        @DisplayName("새로운 IP이면 행을 먼저 만들고 첫 번째 실패로 센다")
        fun createsNewBannedIp() {
            val created = BannedIp(ipAddress = ip)
            every { bannedIpRepository.findForUpdateByIpAddress(ip) } returns created

            bannedIpService.handleLoginFailure(ip)

            verifyOrder {
                bannedIpRepository.insertIfAbsent(ip, any())
                bannedIpRepository.findForUpdateByIpAddress(ip)
            }
            assertEquals(1, created.failureCount)
        }

        @Test
        @DisplayName("기존 IP이면 잠가서 읽은 횟수에 더한다")
        fun updatesExistingBannedIp() {
            val existing = BannedIp(id = 1L, ipAddress = ip, failureCount = 2)
            every { bannedIpRepository.findForUpdateByIpAddress(ip) } returns existing

            bannedIpService.handleLoginFailure(ip)

            assertEquals(3, existing.failureCount)
        }
    }
}
