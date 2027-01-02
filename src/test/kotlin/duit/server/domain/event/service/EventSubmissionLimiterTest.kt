package duit.server.domain.event.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.application.security.AdminAccess
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("행사 제보 횟수")
class EventSubmissionLimiterTest {

    private val adminAccess = mockk<AdminAccess> { every { isGranted() } returns false }
    private val limiter = EventSubmissionLimiter(adminAccess)

    private fun assertRefused(ip: String) =
        assertThat(assertThrows<ApiException> { limiter.count(ip) }.errorCode).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS)

    @Test
    fun `한 주소가 한 시간에 보낼 수 있는 만큼을 넘으면 그 주소만 막는다`() {
        repeat(EventSubmissionLimiter.MAX_PER_IP) { limiter.count("203.0.113.1") }

        assertRefused("203.0.113.1")
        assertThatCode { limiter.count("203.0.113.2") }.doesNotThrowAnyException()
    }

    @Test
    fun `주소를 바꿔 가며 보내도 하루 전체 한도에서 막는다`() {
        repeat(EventSubmissionLimiter.MAX_TOTAL) { limiter.count("198.51.100.$it") }

        assertRefused("203.0.113.1")
    }

    @Test
    fun `관리자와 API 키로 등록하는 행사는 세지 않는다`() {
        every { adminAccess.isGranted() } returns true

        assertThatCode { repeat(EventSubmissionLimiter.MAX_TOTAL * 2) { limiter.count("203.0.113.1") } }.doesNotThrowAnyException()
    }
}
