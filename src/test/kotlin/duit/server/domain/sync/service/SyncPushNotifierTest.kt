package duit.server.domain.sync.service

import duit.server.domain.user.repository.LoginDeviceTokenRow
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.infrastructure.external.firebase.SilentPushSender
import duit.server.infrastructure.external.firebase.SilentPushType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("SyncPushNotifier")
class SyncPushNotifierTest {

    private val userDeviceTokenRepository = mockk<UserDeviceTokenRepository>()
    private val silentPushSender = mockk<SilentPushSender>(relaxed = true)
    private val notifier = SyncPushNotifier(userDeviceTokenRepository, silentPushSender)

    @BeforeEach
    fun setUp() {
        every { userDeviceTokenRepository.findAllOfLoginDevices(any()) } answers {
            firstArg<Collection<Long>>().flatMap { userId -> listOf(PHONE, TABLET).map { LoginDeviceTokenRow(userId, it, "$userId-$it") } }
        }
    }

    @Test
    fun `잠깐 조용해지면 바꾼 기기를 뺀 나머지에 한 번 보낸다`() {
        notifier.changed(USER, PHONE, at(0))
        notifier.changed(USER, PHONE, at(5))

        notifier.sendDue(at(14))
        verifySent(0)

        notifier.sendDue(at(15))
        notifier.sendDue(at(30))
        verifySent(1, listOf("$USER-$TABLET"))
    }

    @Test
    fun `계속 바뀌는 동안에는 1분마다 한 번 보낸다`() {
        for (second in 0..125) {
            notifier.changed(USER, PHONE, at(second))
            notifier.sendDue(at(second))
        }

        verifySent(2)
    }

    @Test
    fun `여러 기기에서 바꿨거나 서버가 바꿨으면 모두에게 보낸다`() {
        notifier.changed(USER, PHONE, at(0))
        notifier.changed(USER, TABLET, at(1))
        notifier.changed(OTHER_USER, null, at(1))

        notifier.sendDue(at(20))

        verifySent(1, listOf("$USER-$PHONE", "$USER-$TABLET", "$OTHER_USER-$PHONE", "$OTHER_USER-$TABLET"))
    }

    @Test
    fun `서버가 꺼질 때는 기다리지 않고 보낸다`() {
        notifier.changed(USER, PHONE, at(0))

        notifier.sendAll()

        verifySent(1, listOf("$USER-$TABLET"))
    }

    private fun verifySent(times: Int, tokens: List<String>? = null) = verify(exactly = times) {
        silentPushSender.sendAfterCommit(tokens?.let { expected -> match { it.toSet() == expected.toSet() } } ?: any(), SilentPushType.SYNC)
    }

    private fun at(seconds: Int): Long = Duration.ofSeconds(seconds.toLong()).toNanos()

    companion object {
        private const val USER = 1L
        private const val OTHER_USER = 2L
        private const val PHONE = 10L
        private const val TABLET = 20L
    }
}
