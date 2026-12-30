package duit.server.domain.duty.service

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("근무표 셈하기")
class DutyCalendarTest {

    @Nested
    @DisplayName("근무")
    inner class Shifts {

        @Test
        fun `나이트는 아침에 끝나야 끝난 것으로 센다`() {
            val roster = arrayOf(13 to "N", 14 to "N", 15 to "N", 16 to "O", 20 to "D")

            val during = calendar(at(15, 6, 59), *roster).count(day(1), day(31)) { it.letter == "N" }
            assertThat(during.finished).containsExactly(day(13))
            assertThat(during.left).containsExactly(day(14), day(15))
            assertThat(during.total).isEqualTo(3)

            val after = calendar(at(15, 7, 0), *roster).count(day(1), day(31)) { it.letter == "N" }
            assertThat(after.finished).containsExactly(day(13), day(14))
        }

        @Test
        fun `쉬는 날은 하루가 지나야 끝난 것으로 센다`() {
            val count = calendar(at(16, 23, 50), 15 to "O", 16 to "O", 17 to "O").count(day(1), day(31))

            assertThat(count.finished).containsExactly(day(15))
            assertThat(count.left).containsExactly(day(16), day(17))
        }

        @Test
        fun `기간 밖의 근무는 세지 않는다`() {
            val count = calendar(at(15, 12), 1 to "N", 10 to "N", 20 to "N").count(day(2), day(19)) { it.letter == "N" }

            assertThat(count.total).isEqualTo(1)
        }

        @Test
        fun `자정을 넘긴 나이트도 지금 하는 근무다`() {
            val roster = arrayOf(14 to "N", 15 to "O")

            assertThat(calendar(at(15, 3), *roster).currentShift()?.date).isEqualTo(day(14))
            assertThat(calendar(at(14, 23), *roster).currentShift()?.date).isEqualTo(day(14))
            assertThat(calendar(at(14, 22, 59), *roster).currentShift()).isNull()
            assertThat(calendar(at(15, 7), *roster).currentShift()).isNull()
        }

        @Test
        fun `다음 근무는 아직 시작하지 않은 것 가운데 가장 이른 것이다`() {
            val roster = arrayOf(15 to "D", 16 to "O", 17 to "E")

            assertThat(calendar(at(15, 6), *roster).nextShift()?.date).isEqualTo(day(15))
            assertThat(calendar(at(15, 7), *roster).nextShift()?.date).isEqualTo(day(17))
            assertThat(calendar(at(18, 7), *roster).nextShift()).isNull()
        }

        @Test
        fun `시각을 정하지 않은 근무는 날짜로만 견준다`() {
            val withoutHours = DefaultDutyTypes["D"]!!.copy(startMinute = null, endMinute = null)
            val calendar = DutyCalendar(mapOf(day(14) to withoutHours, day(15) to withoutHours, day(16) to withoutHours), at(15, 9))

            assertThat(calendar.currentShift()).isNull()
            assertThat(calendar.nextShift()).isEqualTo(DutyShift(day(16), withoutHours, startsAt = null, endsAt = null))
            assertThat(calendar.count(day(1), day(31))).isEqualTo(DutyCount(finished = listOf(day(14)), left = listOf(day(15), day(16))))
        }

        @Test
        fun `자정에 끝나는 근무는 다음 날 0시에 끝난다`() {
            val untilMidnight = DefaultDutyTypes["E"]!!.copy(startMinute = 15 * 60, endMinute = 0)
            val shift = DutyCalendar(mapOf(day(15) to untilMidnight), at(15, 23)).currentShift()

            assertThat(shift?.endsAt).isEqualTo(day(16).atStartOfDay())
        }
    }

    @Nested
    @DisplayName("긴 오프")
    inner class LongOff {

        @Test
        fun `사흘 이상 이어 쉬는 가장 가까운 때를 찾는다`() {
            val calendar = calendar(at(10, 12), 12 to "O", 13 to "O", 14 to "D", 15 to "O", 16 to "O", 17 to "O", 20 to "O", 21 to "O", 22 to "O", 23 to "O")

            assertThat(calendar.nextLongOff()).isEqualTo(DaysOff(day(15), day(17)))
            assertThat(calendar.longestOff()).isEqualTo(DaysOff(day(20), day(23)))
        }

        @Test
        fun `가장 긴 오프는 앞으로 남은 날로 견준다`() {
            val roster = arrayOf(5 to "O", 6 to "O", 7 to "O", 8 to "O", 9 to "O", 10 to "O", 20 to "O", 21 to "O")

            assertThat(calendar(at(10, 12), *roster).longestOff()).isEqualTo(DaysOff(day(20), day(21)))
        }

        @Test
        fun `휴가가 끼어도 이어서 쉬는 것으로 센다`() {
            val off = calendar(at(10, 12), 11 to "O", 12 to "V", 13 to "sl", 14 to "O").nextLongOff()

            assertThat(off?.days).isEqualTo(4)
        }

        @Test
        fun `근무를 넣지 않은 날은 쉬는 날로 보지 않는다`() {
            assertThat(calendar(at(10, 12), 11 to "O", 12 to "O", 14 to "O", 15 to "O").nextLongOff()).isNull()
        }

        @Test
        fun `지금 쉬는 중이면 오늘부터 사흘 이상 남았을 때만 긴 오프다`() {
            val roster = arrayOf(8 to "O", 9 to "O", 10 to "O", 11 to "O", 12 to "O", 20 to "O", 21 to "O", 22 to "O")

            assertThat(calendar(at(10, 12), *roster).nextLongOff()).isEqualTo(DaysOff(day(8), day(12)))
            assertThat(calendar(at(11, 12), *roster).nextLongOff()).isEqualTo(DaysOff(day(20), day(22)))
        }

        @Test
        fun `70일 안에서만 찾는다`() {
            val now = at(10, 12)
            fun offFrom(daysLater: Long) = (0L..2L).associate { now.toLocalDate().plusDays(daysLater + it) to DefaultDutyTypes["O"]!! }

            assertThat(DutyCalendar(offFrom(69), now).nextLongOff()?.days).isEqualTo(3)
            assertThat(DutyCalendar(offFrom(70), now).nextLongOff()).isNull()
        }
    }

    private fun calendar(now: LocalDateTime, vararg roster: Pair<Int, String>) =
        DutyCalendar(roster.associate { (dayOfMonth, typeId) -> day(dayOfMonth) to DefaultDutyTypes[typeId]!! }, now)

    private fun day(dayOfMonth: Int): LocalDate = LocalDate.of(2027, 3, dayOfMonth)

    private fun at(dayOfMonth: Int, hour: Int, minute: Int = 0): LocalDateTime = day(dayOfMonth).atTime(hour, minute)
}
