package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.entity.DutyStatus
import duit.server.domain.duty.entity.DutyTypeDetail
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate
import java.time.LocalTime

@DisplayName("SharedDutyReader — 남에게 보이는 근무")
class SharedDutyReaderTest {

    private val dutyReader = mockk<DutyReader>()
    private val reader = SharedDutyReader(dutyReader)
    private val today = LocalDate.of(2026, 12, 26)
    private val yesterday = today.minusDays(1)

    @Nested
    @DisplayName("보여 주는 것")
    inner class Sharing {

        @Test
        fun `근무는 글자와 이름과 시각까지, 쉬는 날은 오프인지 휴가인지만 보인다`() {
            val shared = share(DutySharing(), today to type("D"), today.plusDays(1) to type("O"), today.plusDays(2) to type("sk"))

            assertThat(shared.duties).isEqualTo(
                mapOf(
                    SharedDuty(DutyKind.DAY, "D", "데이", 420, 900) to listOf(today),
                    SharedDuty(DutyKind.OFF) to listOf(today.plusDays(1)),
                    SharedDuty(DutyKind.LEAVE) to listOf(today.plusDays(2)),
                )
            )
        }

        @Test
        fun `같은 근무를 한 날은 하나로 묶인다`() {
            val shared = share(DutySharing(), today to type("D"), today.plusDays(1) to type("O"), today.plusDays(2) to type("D"))

            assertThat(shared.duties.values).containsExactly(listOf(today, today.plusDays(2)), listOf(today.plusDays(1)))
        }

        @Test
        fun `근무를 보여 주지 않으면 쉬는 날만, 쉬는 날을 보여 주지 않으면 근무만 보인다`() {
            val days = arrayOf(today to type("D"), today.plusDays(1) to type("V"))

            assertThat(share(DutySharing(duty = false), *days).duties.keys).containsExactly(SharedDuty(DutyKind.LEAVE))
            assertThat(share(DutySharing(daysOff = false), *days).duties.keys.map { it.kind }).containsExactly(DutyKind.DAY)
        }

        @Test
        fun `반차는 하루의 일부만 쉬는 날로 보인다`() {
            assertThat(share(DutySharing(), today to type("hf")).duties.keys).containsExactly(SharedDuty(DutyKind.LEAVE, partial = true))
        }

        @Test
        fun `나이트 다음의 쉬는 날은 자고 일어나는 시각부터 빈다`() {
            // 자는 시간을 보여 주지 않아도 만날 약속을 잡을 수 있게 언제부터 비는지는 준다
            val shared = share(DutySharing(sleep = false), yesterday to type("N"), today to type("O"))

            assertThat(shared.duties.keys).containsExactly(SharedDuty(DutyKind.OFF, freeFromMinute = 14 * 60))
            assertThat(shared.sleeps).isEmpty()
        }

        @Test
        fun `자는 시간을 보여 주면 나이트를 마친 날마다 준다`() {
            val shared = share(
                DutySharing(duty = false, daysOff = false, sleep = true),
                yesterday to type("N"), today to type("N"), today.plusDays(1) to type("O"),
            )

            assertThat(shared.duties).isEmpty()
            assertThat(shared.sleeps).isEqualTo(mapOf(SleepTime(420, 840) to listOf(today, today.plusDays(1))))
        }

        @Test
        fun `자정 전에 끝나는 나이트도 끝난 때부터 잔다`() {
            val early = DutyTypeDetail("n", "초저녁", DutyKind.NIGHT, startMinute = 14 * 60, endMinute = 22 * 60)

            val shared = share(DutySharing(sleep = true), today to early)

            assertThat(shared.sleeps).isEqualTo(mapOf(SleepTime(22 * 60, 29 * 60) to listOf(today)))
        }

        @Test
        fun `보이기 시작하는 날 앞의 근무는 보이지 않는다`() {
            val days = arrayOf(today to type("D"), today.plusDays(1) to type("E"))

            assertThat(share(DutySharing(), *days, visibleFrom = today.plusDays(1)).duties.values).containsExactly(listOf(today.plusDays(1)))
            assertThat(share(DutySharing(), *days, visibleFrom = today.plusDays(30))).isEqualTo(SharedDuties())
        }

        @Test
        fun `아무것도 보여 주지 않는 사람의 근무표는 읽지 않는다`() {
            every { dutyReader.read(emptyList(), any(), any()) } returns emptyMap()

            val shared = reader.read(
                listOf(DutyAccess(OWNER, DutySharing(duty = false, daysOff = false, sleep = false, status = true))), today, today,
            )

            assertThat(shared).isEqualTo(mapOf(OWNER to SharedDuties()))
        }

        private fun share(shares: DutySharing, vararg duties: Pair<LocalDate, DutyTypeDetail>, visibleFrom: LocalDate = LocalDate.MIN): SharedDuties {
            every { dutyReader.read(listOf(OWNER), yesterday, any()) } returns mapOf(OWNER to duties.toMap())
            return reader.read(listOf(DutyAccess(OWNER, shares, visibleFrom)), today, today.plusDays(6)).getValue(OWNER)
        }
    }

    @Nested
    @DisplayName("지금 상태")
    inner class Status {

        @ParameterizedTest(name = "어제 {0}, 오늘 {1}, {2} → {3}")
        @CsvSource(
            textBlock = """
                O, D, 06:59, BEFORE_WORK
                O, D, 07:00, WORKING
                O, D, 14:59, WORKING
                O, D, 15:00, AFTER_WORK
                N, O, 06:59, WORKING
                N, O, 07:00, SLEEPING
                N, O, 13:59, SLEEPING
                N, O, 14:00, DAY_OFF
                N, N, 12:00, SLEEPING
                N, N, 22:59, BEFORE_WORK
                N, N, 23:00, WORKING
                N, ,  07:30, SLEEPING
                N, ,  15:00, UNKNOWN
                D, V, 10:00, DAY_OFF
                ,  ,  10:00, UNKNOWN"""
        )
        fun `어제와 오늘의 근무로 셈한다`(before: String?, on: String?, time: LocalTime, expected: DutyStatus) {
            assertThat(statusAt(time, before?.let(::type), on?.let(::type))).isEqualTo(expected)
        }

        @Test
        fun `온콜은 대기하는 시간에만 온콜이고, 그 밖에는 쉬는 날이다`() {
            val call = DutyTypeDetail("C", "온콜", DutyKind.CALL, startMinute = 18 * 60, endMinute = 8 * 60)

            assertThat(statusAt(LocalTime.of(12, 0), null, call)).isEqualTo(DutyStatus.DAY_OFF)
            assertThat(statusAt(LocalTime.of(19, 0), null, call)).isEqualTo(DutyStatus.ON_CALL)
            assertThat(statusAt(LocalTime.of(7, 0), call, null)).isEqualTo(DutyStatus.ON_CALL)
        }

        @Test
        fun `시각을 모르는 근무는 상태도 모른다`() {
            assertThat(statusAt(LocalTime.NOON, null, DutyTypeDetail("H", "주간", DutyKind.DAY))).isEqualTo(DutyStatus.UNKNOWN)
        }

        private fun statusAt(time: LocalTime, before: DutyTypeDetail?, on: DutyTypeDetail?): DutyStatus {
            val duties = listOfNotNull(before?.let { yesterday to it }, on?.let { today to it }).toMap()
            every { dutyReader.read(listOf(OWNER), yesterday, today) } returns mapOf(OWNER to duties)
            return reader.readStatuses(listOf(OWNER), today.atTime(time)).getValue(OWNER)
        }
    }

    private fun type(typeId: String): DutyTypeDetail = DefaultDutyTypes[typeId]!!

    companion object {
        private const val OWNER = 1L
    }
}
