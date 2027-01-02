package duit.server.domain.ward.service

import duit.server.domain.alarm.service.AlarmMessage
import duit.server.domain.alarm.service.MessageAlarmService
import duit.server.domain.ward.entity.WardMember
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.transaction.support.TransactionTemplate
import java.time.YearMonth

@DisplayName("WardNotices")
class WardNoticesTest {

    private val messageAlarmService = mockk<MessageAlarmService>()
    private val wardNotices = WardNotices(messageAlarmService, TransactionTemplate(mockk(relaxed = true))) { it.run() }

    @Test
    fun `그사이 탈퇴한 사람이 있어도 나머지는 받는다`() {
        val withdrawnId = 2L
        val received = mutableListOf<Long>()
        every { messageAlarmService.send(any(), any()) } answers {
            val userIds = firstArg<List<AlarmMessage>>().map { it.userId }
            if (withdrawnId in userIds) throw DataIntegrityViolationException("없는 회원")
            received += userIds
        }

        wardNotices.rosterChanged(YearMonth.of(2027, 1), mapOf(memberOf(1L) to 3, memberOf(withdrawnId) to 1, memberOf(3L) to 2))

        assertThat(received).containsExactly(1L, 3L)
    }

    private fun memberOf(userId: Long) = mockk<WardMember>(relaxed = true) { every { user.id } returns userId }
}
