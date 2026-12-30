package duit.server.application.security

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("SignedOutDevices")
class SignedOutDevicesTest {

    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val devices = SignedOutDevices()

    @Test
    fun `로그아웃한 적이 없는 기기의 토큰은 그대로 받는다`() {
        assertFalse(devices.isSignedOut(DeviceSession(deviceId = 1, sessionNo = 1)))
    }

    @Test
    fun `로그아웃 전에 받은 토큰만 가려낸다`() {
        devices.add(deviceId = 1, sessionNo = 3, signedOutAt = now)

        assertTrue(devices.isSignedOut(DeviceSession(1, 1)))
        assertTrue(devices.isSignedOut(DeviceSession(1, 2)))
        assertFalse(devices.isSignedOut(DeviceSession(1, 3)))
        assertFalse(devices.isSignedOut(DeviceSession(2, 1)))
    }

    @Test
    fun `늦게 도착한 예전 로그아웃이 새 로그아웃을 덮지 않는다`() {
        devices.add(deviceId = 1, sessionNo = 3, signedOutAt = now)
        devices.add(deviceId = 1, sessionNo = 2, signedOutAt = now.minusMinutes(1))

        assertTrue(devices.isSignedOut(DeviceSession(1, 2)))
    }

    @Test
    fun `토큰이 모두 만료된 기기는 잊는다`() {
        devices.add(deviceId = 1, sessionNo = 2, signedOutAt = now.minusDays(2))
        devices.add(deviceId = 2, sessionNo = 2, signedOutAt = now)

        devices.forgetSignedOutBefore(now.minusDays(1))

        assertFalse(devices.isSignedOut(DeviceSession(1, 1)))
        assertTrue(devices.isSignedOut(DeviceSession(2, 1)))
    }
}
