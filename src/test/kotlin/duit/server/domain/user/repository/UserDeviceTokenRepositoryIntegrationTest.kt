package duit.server.domain.user.repository

import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("UserDeviceTokenRepository - 여러 사람의 토큰을 한 번에")
class UserDeviceTokenRepositoryIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var userDeviceTokenRepository: UserDeviceTokenRepository

    private fun user(name: String): User =
        TestFixtures.user(nickname = name, providerId = "token-$name").also(entityManager::persist)

    @Test
    fun `기기별로 로그인하지 않는 앱의 토큰도 빠지지 않고, 어느 기기의 것인지 함께 나온다`() {
        val sua = user("수아")
        val minji = user("민지")
        val stranger = user("다른 사람").apply { registerDeviceToken("stranger", null) }
        val phone = LoginDevice(
            user = sua, deviceKey = "phone", name = "iPhone", platform = DevicePlatform.IPHONE,
            authTime = 0, openedAt = LocalDateTime.now(),
        ).also(entityManager::persist)
        sua.registerDeviceToken("sua-new", phone)
        sua.registerDeviceToken("sua-old", null)
        minji.registerDeviceToken("minji-old", null)
        entityManager.flush()

        assertThat(userDeviceTokenRepository.findAllByUserIdIn(listOf(sua.id!!, minji.id!!))).containsExactlyInAnyOrder(
            UserTokenRow(sua.id!!, "sua-new", loginDeviceId = phone.id),
            UserTokenRow(sua.id!!, "sua-old", loginDeviceId = null),
            UserTokenRow(minji.id!!, "minji-old", loginDeviceId = null),
        )
        assertThat(userDeviceTokenRepository.findAllOfLoginDevices(listOf(sua.id!!, minji.id!!, stranger.id!!)))
            .containsExactly(LoginDeviceTokenRow(sua.id!!, phone.id!!, "sua-new"))
    }
}
