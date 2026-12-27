package duit.server.application.scheduler

import duit.server.domain.wake.repository.UnansweredAlarm
import duit.server.domain.wake.service.WakeCleanupService
import duit.server.domain.wake.service.WakeHelperService
import duit.server.domain.wake.service.WakeReminderService
import duit.server.domain.wake.service.WakeWatcher
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("WakeScheduler - 답이 없는 알람을 1분마다 살피기")
class WakeSchedulerTest {

    private val wakeWatcher = mockk<WakeWatcher>()
    private val wakeReminderService = mockk<WakeReminderService>()
    private val wakeHelperService = mockk<WakeHelperService>()
    private val wakeCleanupService = mockk<WakeCleanupService>()
    private val scheduler = WakeScheduler(wakeWatcher, wakeReminderService, wakeHelperService, wakeCleanupService)

    private val start = LocalDateTime.of(2026, 12, 28, 5, 0, 5)

    /** 실제로 살핀 분 (켜진 때부터) */
    private val checked = mutableListOf<Int>()

    @BeforeEach
    fun setUp() {
        every { wakeWatcher.findUnanswered(any()) } returns listOf(UnansweredAlarm(1, 1))
        every { wakeWatcher.check(any(), any()) } just Runs
    }

    @Test
    fun `서버가 켜지면 폰에 쌓인 답이 들어올 5분을 기다린 뒤에 살핀다`() {
        run(0..7)

        assertThat(checked).containsExactly(5, 6, 7)
    }

    @Test
    fun `한 번 거른 것은 그대로 이어서 살피고, 3분 동안 살피지 못했으면 다시 기다린다`() {
        run(0..5)
        run(7..7)
        run(10..16)

        assertThat(checked).containsExactly(5, 7, 15, 16)
    }

    @Test
    fun `DB 가 답하지 않으면 예외를 던지지 않고, 살아난 뒤에 다시 기다린다`() {
        run(0..5)
        every { wakeWatcher.findUnanswered(any()) } throws RuntimeException("DB 연결 실패")
        run(6..6)
        every { wakeWatcher.findUnanswered(any()) } returns emptyList()
        run(7..12)

        assertThat(checked).containsExactly(5, 12)
    }

    @Test
    fun `저녁 알림과 정리는 실패해도 예외를 던지지 않는다`() {
        every { wakeReminderService.remindUnconfirmed(any()) } throws RuntimeException("DB 연결 실패")
        every { wakeHelperService.endLost() } throws RuntimeException("DB 연결 실패")
        every { wakeCleanupService.deleteOld(any()) } throws RuntimeException("DB 연결 실패")

        scheduler.remindUnconfirmed()
        scheduler.endLostHelpers()
        scheduler.deleteOld()

        verify(exactly = 1) { wakeReminderService.remindUnconfirmed(any()) }
        verify(exactly = 1) { wakeHelperService.endLost() }
        verify(exactly = 1) { wakeCleanupService.deleteOld(any()) }
    }

    /** 켜지고 [minutes] 분 뒤에 도는 것들 */
    private fun run(minutes: IntRange) = minutes.forEach { minute ->
        val now = start.plusMinutes(minute.toLong())
        every { wakeWatcher.check(any(), now) } answers { checked += minute }
        scheduler.checkUnanswered(now)
    }
}
