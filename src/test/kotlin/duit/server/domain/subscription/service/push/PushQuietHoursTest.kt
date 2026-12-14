package duit.server.domain.subscription.service.push

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@DisplayName("PushQuietHours - 구독 푸시 조용한 시간")
class PushQuietHoursTest {

    private val quietHours = PushQuietHours(enabled = true)

    @ParameterizedTest(name = "{0} 조용한 시간 = {1}")
    @CsvSource("20:59:59, false", "21:00, true", "23:30, true", "00:00, true", "07:59:59, true", "08:00, false", "14:00, false")
    fun isQuiet(time: String, expected: Boolean) {
        assertThat(quietHours.isQuiet(LocalDate.of(2026, 12, 12).atTime(LocalTime.parse(time)))).isEqualTo(expected)
    }

    @Test
    fun `끄면 언제든 바로 보낸다`() {
        assertThat(PushQuietHours(enabled = false).isQuiet(LocalDateTime.of(2026, 12, 12, 3, 0))).isFalse()
    }

    @Test
    fun `지금이 조용한 시간인지는 주어진 시계로 판단한다`() {
        assertThat(PushQuietHours(enabled = true, clock = clockAt(23, 30)).isQuietNow()).isTrue()
        assertThat(PushQuietHours(enabled = true, clock = clockAt(9, 0)).isQuietNow()).isFalse()
        assertThat(PushQuietHours(enabled = false, clock = clockAt(23, 30)).isQuietNow()).isFalse()
    }

    private fun clockAt(hour: Int, minute: Int): Clock {
        val zone = ZoneId.of("Asia/Seoul")
        return Clock.fixed(LocalDateTime.of(2026, 12, 12, hour, minute).atZone(zone).toInstant(), zone)
    }
}
