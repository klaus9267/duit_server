package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.service.AssistantThreadService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDateTime

@DisplayName("AI 비서 차례 목록")
class TurnHubTest {
    private val properties = AssistantProperties()
    private val threadService = mockk<AssistantThreadService> { every { renew(any(), any()) } returns true }
    private val hub = TurnHub(properties, threadService)
    private val channel = TurnChannel(1L, 7L, "m-1", LocalDateTime.of(2027, 1, 2, 9, 0), "token", ObjectMapper()).also(hub::register)

    @AfterEach
    fun tearDown() = hub.destroy()

    @Test
    fun `도는 차례의 잠금은 하트비트마다 늦춘다`() {
        hub.tick(after(properties.run.streamTimeout))

        verify(exactly = 1) { threadService.renew(7L, "token") }
        assertThat(channel.isFinished).isFalse()
    }

    @Test
    fun `제한 시간이 한참 지나도 끝나지 않은 차례는 닫고 잠금을 더 늦추지 않는다`() {
        val late = after(properties.run.streamTimeout.plusMinutes(2))

        repeat(2) { hub.tick(late) }

        verify(exactly = 0) { threadService.renew(any(), any()) }
        assertThat(channel.finishedStatus).isEqualTo(AssistantTurnStatus.FAILED)
        assertThat(hub.running()).isEmpty()
    }

    private fun after(elapsed: Duration) = channel.startedAtNanos + elapsed.toNanos()
}
