package duit.server.domain.wake.service

import duit.server.domain.wake.repository.UnansweredAlarm
import duit.server.domain.wake.repository.WakePhoneRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

@DisplayName("WakeWatcher - 실패한 사람")
class WakeWatcherTest {

    private val wakePhoneRepository = mockk<WakePhoneRepository>()
    private val wakeWatcher = WakeWatcher(
        wakePhoneRepository, mockk(), mockk(), mockk(), mockk(), mockk(), mockk(),
        TransactionTemplate(mockk<PlatformTransactionManager>(relaxed = true)),
    )

    @Test
    fun `한 사람의 것이 실패해도 나머지는 살핀다`() {
        every { wakePhoneRepository.findForUpdate(1) } throws RuntimeException("DB 연결 실패")
        every { wakePhoneRepository.findForUpdate(2) } returns null

        wakeWatcher.check(listOf(UnansweredAlarm(id = 10, userId = 1), UnansweredAlarm(id = 20, userId = 2)), LocalDateTime.now())

        verify(exactly = 1) { wakePhoneRepository.findForUpdate(2) }
    }
}
