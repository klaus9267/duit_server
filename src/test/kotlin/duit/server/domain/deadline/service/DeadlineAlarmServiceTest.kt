package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.common.lease.SchedulerLeaseService
import duit.server.domain.deadline.dto.BookmarkedDeadline
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.dto.DeadlineTargetLabel
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.deadline.entity.DeadlineAlarmRun
import duit.server.domain.deadline.repository.DeadlineAlarmRunRepository
import duit.server.infrastructure.external.discord.DiscordService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@DisplayName("DeadlineAlarmService - 마감 알림 회차")
class DeadlineAlarmServiceTest {

    private val today = LocalDate.of(2026, 12, 27)
    private val nine = today.atTime(9, 0)
    private val noon = today.atTime(12, 0)
    private val evening = today.atTime(20, 0)

    private lateinit var leaseService: SchedulerLeaseService
    private lateinit var runRepository: DeadlineAlarmRunRepository
    private lateinit var planner: DeadlineAlarmPlanner
    private lateinit var writer: DeadlineAlarmWriter
    private lateinit var discordService: DiscordService
    private lateinit var service: DeadlineAlarmService

    /** 끝낸 것으로 적힌 회차 */
    private val finished = mutableListOf<LocalDateTime>()
    private val clock = MovableClock()

    @BeforeEach
    fun setUp() {
        leaseService = mockk()
        runRepository = mockk()
        planner = mockk()
        writer = mockk()
        discordService = mockk(relaxed = true)
        every { leaseService.runExclusively(any(), any(), any()) } answers {
            thirdArg<() -> Unit>().invoke()
            true
        }
        every { leaseService.tryAcquire(any(), any(), any()) } returns true
        every { runRepository.findAllById(any()) } answers {
            firstArg<Iterable<LocalDateTime>>().filter { it in finished }.map { DeadlineAlarmRun(it, it, 0) }
        }
        every { planner.planSlot(any(), any()) } returns DeadlineAlarmSlotPlan(emptyList(), 0)
        every { writer.raise(any(), any()) } returns Unit
        every { writer.finish(any(), any(), any()) } answers { finished += firstArg<LocalDateTime>() }

        service = DeadlineAlarmService(leaseService, runRepository, planner, writer, discordService)
    }

    private fun runAt(hour: Int, minute: Int = 0) {
        clock.now = today.atTime(hour, minute)
        service.sendDueSlots(clock)
    }

    private fun draft(userId: Long, targetId: Long = 1L): DeadlineAlarmDraft {
        val target = DeadlineTarget(AlarmTargetType.JOB_POSTING, targetId)
        val bookmark = BookmarkedDeadline(
            userId = userId,
            target = target,
            original = target,
            priority = 0,
            closesAt = today.plusDays(3).atStartOfDay(),
            opensAt = null,
            bookmarkedAt = null,
            preference = DeadlineAlarmPreference.DEFAULT,
        )
        return DeadlineAlarmDraft(
            BookmarkAlarm(bookmark, DeadlineAlarmKind.DEADLINE, nine, daysBefore = 3),
            DeadlineTargetLabel("가람대학교병원", "신규간호사 채용"),
            previousAlarmId = null,
        )
    }

    private fun reportCount(count: Int) = verify(exactly = count) {
        discordService.sendServerErrorNotification("DEADLINE_ALARM_ERROR", any(), any(), any(), any())
    }

    @Nested
    @DisplayName("언제 도나")
    inner class Slots {

        @Test
        fun `9시 전에는 하지 않는다`() {
            runAt(8, 59)

            verify(exactly = 0) { leaseService.runExclusively(any(), any(), any()) }
        }

        @Test
        fun `지난 회차를 차례로 하고 끝낸 회차는 다시 하지 않는다`() {
            runAt(9)
            assertThat(finished).containsExactly(nine)

            runAt(12, 5)
            runAt(20, 55)
            assertThat(finished).containsExactly(nine, noon, evening)

            runAt(20, 55)
            verify(exactly = 3) { planner.planSlot(any(), any()) }
        }

        @Test
        fun `9시에 돌지 못했으면 11시에 켜져도 9시 회차를 한다`() {
            runAt(11, 0)

            assertThat(finished).containsExactly(nine)
            verify(exactly = 1) { planner.planSlot(nine, today.atTime(11, 0)) }
        }

        @Test
        fun `하루 내내 꺼져 있다가 저녁에 켜지면 세 회차를 차례로 한다`() {
            runAt(20, 30)

            assertThat(finished).containsExactly(nine, noon, evening)
        }

        @Test
        fun `21시부터는 남은 회차가 있어도 하지 않는다`() {
            runAt(21)
            runAt(23, 59)

            assertThat(finished).isEmpty()
            verify(exactly = 0) { leaseService.runExclusively(any(), any(), any()) }
        }

        @Test
        fun `다른 서버가 보내는 중이면 하지 않는다`() {
            every { leaseService.runExclusively(any(), any(), any()) } returns false

            runAt(9)

            verify(exactly = 0) { planner.planSlot(any(), any()) }
        }

        @Test
        fun `임대를 기다리는 사이 다른 서버가 끝냈으면 하지 않는다`() {
            every { leaseService.runExclusively(any(), any(), any()) } answers {
                finished += nine
                thirdArg<() -> Unit>().invoke()
                true
            }

            runAt(9)

            verify(exactly = 0) { planner.planSlot(any(), any()) }
        }
    }

    @Nested
    @DisplayName("나눠 보내기")
    inner class Chunks {

        @Test
        fun `사용자 500명마다 나누고, 한 사람의 알림은 나누지 않는다`() {
            val drafts = (1L..1_001L).flatMap { userId -> listOf(draft(userId, 1L), draft(userId, 2L)) }.shuffled()
            every { planner.planSlot(nine, any()) } returns DeadlineAlarmSlotPlan(drafts, total = 2_010)
            val chunks = mutableListOf<List<DeadlineAlarmDraft>>()
            every { writer.raise(capture(chunks), any()) } returns Unit

            runAt(9)

            assertThat(chunks.map { chunk -> chunk.map { it.alarm.userId }.distinct().size }).containsExactly(500, 500, 1)
            assertThat(chunks.flatMap { chunk -> chunk.map { it.alarm.userId }.distinct() }).doesNotHaveDuplicates()
            // 앞선 실행에서 올린 것까지 더해 적는다
            verify(exactly = 1) { writer.finish(nine, 2_010, today.atTime(9, 0)) }
        }

        @Test
        fun `한 묶음이 실패해도 나머지는 보내고, 회차는 끝내지 않아 다음에 다시 한다`() {
            val drafts = (1L..1_200L).map { draft(it) }
            every { planner.planSlot(nine, any()) } returns DeadlineAlarmSlotPlan(drafts, drafts.size)
            every { writer.raise(match { chunk -> chunk.any { it.alarm.userId == 1L } }, any()) } throws IllegalStateException("lock timeout")

            runAt(9)

            verify(exactly = 3) { writer.raise(any(), any()) }
            assertThat(finished).isEmpty()

            every { planner.planSlot(nine, any()) } returns DeadlineAlarmSlotPlan(drafts.take(500), drafts.size)
            every { writer.raise(any(), any()) } returns Unit
            runAt(9, 5)

            assertThat(finished).containsExactly(nine)
            verify(exactly = 1) { writer.finish(nine, 1_200, any()) }
        }

        @Test
        fun `실패는 회차마다 한 번만 알리고 다음 회차는 그대로 한다`() {
            every { planner.planSlot(nine, any()) } throws IllegalStateException("db down")

            runAt(9)
            runAt(9, 5)
            reportCount(1)

            runAt(12)
            reportCount(1)
            assertThat(finished).containsExactly(noon)

            every { planner.planSlot(evening, any()) } throws IllegalStateException("db down")
            runAt(20)
            reportCount(2)
        }

        @Test
        fun `보내다 밤이 되면 멈추고 끝내지 않는다`() {
            every { planner.planSlot(evening, any()) } returns DeadlineAlarmSlotPlan((1L..1_000L).map { draft(it) }, 1_000)
            finished += listOf(nine, noon)
            every { writer.raise(any(), any()) } answers { clock.now = today.atTime(21, 0) }

            runAt(20, 55)

            verify(exactly = 1) { writer.raise(any(), any()) }
            assertThat(finished).doesNotContain(evening)
            reportCount(0)
        }

        @Test
        fun `보내다 임대를 놓치면 멈춘다`() {
            every { planner.planSlot(any(), any()) } returns DeadlineAlarmSlotPlan((1L..1_000L).map { draft(it) }, 1_000)
            every { leaseService.tryAcquire(any(), any(), any()) } returnsMany listOf(true, false)

            runAt(12)

            verify(exactly = 1) { writer.raise(any(), any()) }
            verify(exactly = 1) { planner.planSlot(any(), any()) }
            assertThat(finished).isEmpty()
        }
    }

    private class MovableClock : Clock() {
        lateinit var now: LocalDateTime

        override fun instant(): Instant = now.atZone(zone).toInstant()
        override fun getZone(): ZoneId = ZoneId.systemDefault()
        override fun withZone(zone: ZoneId): Clock = this
    }
}
