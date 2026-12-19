package duit.server.domain.volunteer.dto

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

class VolunteerCursorTest {

    @Test
    fun `정렬마다 커서를 싸고 푼다`() {
        val deadline = VolunteerCursor.Deadline(LocalDate.of(2026, 12, 31), 10)
        val latest = VolunteerCursor.Latest(LocalDateTime.of(2026, 12, 20, 9, 30), 11)
        val distance = VolunteerCursor.Distance(1_234, 12)

        assertThat(VolunteerCursor.decode(deadline.encode(), VolunteerSort.DEADLINE)).isEqualTo(deadline)
        assertThat(VolunteerCursor.decode(latest.encode(), VolunteerSort.LATEST)).isEqualTo(latest)
        assertThat(VolunteerCursor.decode(distance.encode(), VolunteerSort.DISTANCE)).isEqualTo(distance)
    }

    @Test
    fun `정렬이 다른 커서나 깨진 커서는 400`() {
        val deadline = VolunteerCursor.Deadline(LocalDate.of(2026, 12, 31), 10).encode()

        assertThatThrownBy { VolunteerCursor.decode(deadline, VolunteerSort.LATEST) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { VolunteerCursor.decode("not-base64!", VolunteerSort.DEADLINE) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
