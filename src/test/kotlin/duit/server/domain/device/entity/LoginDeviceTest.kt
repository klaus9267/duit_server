package duit.server.domain.device.entity

import duit.server.domain.device.dto.LoginDeviceRequest
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZoneId

@DisplayName("LoginDevice")
class LoginDeviceTest {

    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 26, 12, 0)
    private val nowSeconds = now.atZone(ZoneId.systemDefault()).toEpochSecond()

    @Test
    fun `로그인해 있는 기기는 저장해 둔 소셜 로그인으로 다시 들어온다`() {
        assertTrue(device().accepts(nowSeconds - 86_400))
    }

    @Test
    fun `로그아웃한 기기는 그 뒤에 한 소셜 로그인만 받는다`() {
        val device = device().apply { signOut(now) }

        assertFalse(device.accepts(nowSeconds - 86_400))
        assertFalse(device.accepts(nowSeconds))
        assertTrue(device.accepts(nowSeconds + 1))
    }

    @Test
    fun `로그아웃할 때마다 로그인 번호가 하나씩 오르고, 이미 로그아웃한 기기면 그대로다`() {
        val device = device()

        device.signOut(now)
        device.signOut(now.plusMinutes(1))
        assertEquals(2, device.sessionNo)
        assertEquals(now, device.signedOutAt)

        device.signIn("iPhone", DevicePlatform.IPHONE, "1.8.0", nowSeconds + 60)
        assertEquals(2, device.sessionNo)
        device.signOut(now.plusMinutes(2))
        assertEquals(3, device.sessionNo)
    }

    @Test
    fun `로그아웃하면 이 기기의 일지도 잠긴다`() {
        val device = device().apply { openDiary("diary-vault-id-0001") }
        assertEquals("diary-vault-id-0001", device.diaryVaultId)

        device.signOut(now)
        assertNull(device.diaryVaultId)
        // 다시 로그인해도 비밀번호를 넣기 전에는 열리지 않는다
        device.signIn("iPhone", DevicePlatform.IPHONE, "1.8.0", nowSeconds + 60)
        assertNull(device.diaryVaultId)
    }

    @Test
    fun `기기 이름은 줄바꿈과 남는 빈칸을 정리하고 40자까지만 쓴다`() {
        assertEquals("내 iPhone 📱", request(name = "  내\n\tiPhone 📱 ").displayName())
        assertEquals("가".repeat(40), request(name = "가".repeat(60)).displayName())
        assertEquals("a".repeat(39), request(name = "a".repeat(39) + "😀").displayName())
        assertEquals("이름 없는 기기", request(name = " \u0000 ").displayName())
    }

    @Test
    fun `앱 버전이 비어 있으면 모르는 것으로 둔다`() {
        assertNull(request(appVersion = " ").tidiedAppVersion())
        assertNull(request(appVersion = null).tidiedAppVersion())
        assertEquals("1.8.0+231", request(appVersion = "1.8.0+231").tidiedAppVersion())
    }

    private fun request(name: String = "iPhone", appVersion: String? = null) =
        LoginDeviceRequest(key = "0123456789abcdef", name = name, platform = DevicePlatform.IPHONE, appVersion = appVersion)

    private fun device() = LoginDevice(
        id = 1,
        user = TestFixtures.user(),
        deviceKey = "0123456789abcdef",
        name = "iPhone",
        platform = DevicePlatform.IPHONE,
        authTime = nowSeconds - 86_400,
        openedAt = now,
    )
}
