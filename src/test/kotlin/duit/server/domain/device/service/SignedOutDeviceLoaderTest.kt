package duit.server.domain.device.service

import duit.server.application.security.DeviceSession
import duit.server.application.security.SignedOutDevices
import duit.server.domain.device.repository.SignedOutDeviceRow
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.dao.DataAccessResourceFailureException
import java.time.Duration
import java.time.LocalDateTime

@DisplayName("SignedOutDeviceLoader")
class SignedOutDeviceLoaderTest {

    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val service = mockk<LoginDeviceService>()
    private val devices = SignedOutDevices()
    private val loader = SignedOutDeviceLoader(service, devices, Duration.ofDays(7).toMillis())

    @Test
    fun `처음에는 토큰 유효 기간만큼 읽고, 그 뒤로는 지난번에 읽은 때부터 조금 겹쳐 읽는다`() {
        every { service.findSignedOutSince(any()) } returns emptyList()

        loader.refresh(now)
        loader.refresh(now.plusSeconds(10))

        verifyOrder {
            service.findSignedOutSince(now.minusDays(7))
            service.findSignedOutSince(now.minusMinutes(1))
        }
    }

    @Test
    fun `DB 가 안 되면 읽어 둔 것으로 계속 판단하고, 되살아나면 놓친 때부터 읽는다`() {
        every { service.findSignedOutSince(now.minusDays(7)) } returns listOf(SignedOutDeviceRow(1, 2, now.minusDays(1)))
        loader.refresh(now)

        every { service.findSignedOutSince(any()) } throws DataAccessResourceFailureException("DB 장애")
        assertDoesNotThrow { loader.refresh(now.plusMinutes(5)) }
        assertTrue(devices.isSignedOut(DeviceSession(1, 1)))

        every { service.findSignedOutSince(now.minusMinutes(1)) } returns listOf(SignedOutDeviceRow(2, 2, now.plusMinutes(3)))
        loader.refresh(now.plusMinutes(10))
        assertTrue(devices.isSignedOut(DeviceSession(2, 1)))
    }

    @Test
    fun `토큰이 모두 만료된 기기는 메모리에서 지운다`() {
        every { service.findSignedOutSince(any()) } returnsMany listOf(listOf(SignedOutDeviceRow(1, 2, now.minusDays(6))), emptyList())

        loader.refresh(now)
        assertTrue(devices.isSignedOut(DeviceSession(1, 1)))

        loader.refresh(now.plusDays(2))
        assertFalse(devices.isSignedOut(DeviceSession(1, 1)))
    }
}
