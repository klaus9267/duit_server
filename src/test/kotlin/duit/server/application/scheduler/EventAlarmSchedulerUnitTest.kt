package duit.server.application.scheduler

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmService
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.repository.EventRepository
import duit.server.domain.host.entity.Host
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.scheduling.TaskScheduler
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@DisplayName("EventAlarmScheduler 단위 테스트")
class EventAlarmSchedulerUnitTest {
    private val zoneId = ZoneId.of("Asia/Seoul")

    private lateinit var eventRepository: EventRepository
    private lateinit var alarmService: AlarmService
    private lateinit var taskScheduler: TaskScheduler
    private lateinit var scheduler: EventAlarmScheduler

    private val host = Host(id = 1L, name = "테스트")

    @BeforeEach
    fun setUp() {
        eventRepository = mockk()
        alarmService = mockk(relaxed = true)
        taskScheduler = mockk(relaxed = true)
        scheduler = EventAlarmScheduler(eventRepository, alarmService, taskScheduler)

        every { eventRepository.findEventsByDateField(any(), any(), any()) } returns emptyList()
    }

    private fun createEvent(
        id: Long,
        startAt: LocalDateTime,
        endAt: LocalDateTime? = startAt.plusDays(1),
    ) = Event(
        id = id,
        title = "테스트 행사 $id",
        startAt = startAt,
        endAt = endAt,
        recruitmentStartAt = null,
        recruitmentEndAt = null,
        uri = "https://example.com",
        thumbnail = null,
        eventType = "CONFERENCE",
        status = EventStatus.RECRUITING,
        statusGroup = EventStatusGroup.ACTIVE,
        hosts = listOf(host)
    )

    @Nested
    @DisplayName("createDailyAlarms")
    inner class CreateDailyAlarmsTests {

        @Test
        @DisplayName("행사 시작만 예약한다 (모집 시작·마감은 마감 알림이 맡는다)")
        fun `행사 시작만 조회`() {
            scheduler.createDailyAlarms()

            verify(exactly = 1) { eventRepository.findEventsByDateField("START_AT", any(), any()) }
            verify(exactly = 0) { eventRepository.findEventsByDateField("RECRUITMENT_START_AT", any(), any()) }
            verify(exactly = 0) { eventRepository.findEventsByDateField("RECRUITMENT_END_AT", any(), any()) }
        }

        @Test
        @DisplayName("이벤트가 있으면 TaskScheduler에 스케줄한다")
        fun `미래 알람 시각이면 스케줄`() {
            val now = LocalDateTime.now()
            val event = createEvent(
                id = 1L,
                startAt = now.plusDays(1).plusHours(10)
            )
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            scheduler.createDailyAlarms()

            verify(exactly = 1) { taskScheduler.schedule(any<Runnable>(), any<Instant>()) }
        }

        @Test
        @DisplayName("알람 시각이 과거이면 스케줄하지 않는다")
        fun `과거 알람 시각이면 스케줄 안함`() {
            val now = LocalDateTime.now()
            val event = createEvent(
                id = 1L,
                startAt = now.minusHours(12)
            )
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            scheduler.createDailyAlarms()

            verify(exactly = 0) { taskScheduler.schedule(any<Runnable>(), any<Instant>()) }
        }

        @Test
        @DisplayName("이벤트가 없으면 스케줄하지 않는다")
        fun `빈 목록이면 스케줄 안함`() {
            scheduler.createDailyAlarms()

            verify(exactly = 0) { taskScheduler.schedule(any<Runnable>(), any<Instant>()) }
        }
    }

    @Nested
    @DisplayName("알람 시각 계산")
    inner class AlarmTimeCalculationTests {

        @Test
        @DisplayName("행사 시간이 20시 이후면 전날 20시에 스케줄한다")
        fun `20시 이후 이벤트는 전날 20시로 보정`() {
            val event = createEvent(
                id = 1L,
                startAt = LocalDateTime.now().plusDays(2).withHour(21).withMinute(30).withSecond(0).withNano(0)
            )
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val capturedInstants = mutableListOf<Instant>()
            every { taskScheduler.schedule(any<Runnable>(), capture(capturedInstants)) } returns mockk()

            scheduler.createDailyAlarms()

            assertEquals(1, capturedInstants.size)
            assertEquals(
                event.startAt!!.toLocalDate().minusDays(1).atTime(20, 0).atZone(zoneId).toInstant(),
                capturedInstants.first()
            )
        }

        @Test
        @DisplayName("행사 시간이 07시 이하면 전날 20시에 스케줄한다")
        fun `07시 이하 이벤트는 전날 20시로 보정`() {
            val event = createEvent(
                id = 2L,
                startAt = LocalDateTime.now().plusDays(2).withHour(4).withMinute(0).withSecond(0).withNano(0)
            )
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val capturedInstants = mutableListOf<Instant>()
            every { taskScheduler.schedule(any<Runnable>(), capture(capturedInstants)) } returns mockk()

            scheduler.createDailyAlarms()

            assertEquals(1, capturedInstants.size)
            assertEquals(
                event.startAt!!.toLocalDate().minusDays(1).atTime(20, 0).atZone(zoneId).toInstant(),
                capturedInstants.first()
            )
        }

        @Test
        @DisplayName("행사 시간이 정확히 07시면 전날 20시에 스케줄한다")
        fun `07시 경계값은 전날 20시`() {
            val event = createEvent(
                id = 3L,
                startAt = LocalDateTime.now().plusDays(2).withHour(7).withMinute(0).withSecond(0).withNano(0)
            )
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val capturedInstants = mutableListOf<Instant>()
            every { taskScheduler.schedule(any<Runnable>(), capture(capturedInstants)) } returns mockk()

            scheduler.createDailyAlarms()

            assertEquals(1, capturedInstants.size)
            assertEquals(
                event.startAt!!.toLocalDate().minusDays(1).atTime(20, 0).atZone(zoneId).toInstant(),
                capturedInstants.first()
            )
        }

        @Test
        @DisplayName("행사 시간이 07시 1분이면 하루 전 같은 시각에 스케줄한다")
        fun `07시 1분은 기존 24시간 전 규칙 유지`() {
            val event = createEvent(
                id = 4L,
                startAt = LocalDateTime.now().plusDays(2).withHour(7).withMinute(1).withSecond(0).withNano(0)
            )
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val capturedInstants = mutableListOf<Instant>()
            every { taskScheduler.schedule(any<Runnable>(), capture(capturedInstants)) } returns mockk()

            scheduler.createDailyAlarms()

            assertEquals(1, capturedInstants.size)
            assertEquals(
                event.startAt!!.minusDays(1).atZone(zoneId).toInstant(),
                capturedInstants.first()
            )
        }
    }

    @Nested
    @DisplayName("스케줄된 Runnable 실행 검증")
    inner class ScheduledRunnableTests {

        @Test
        @DisplayName("스케줄된 Runnable이 실행되면 alarmService.createAlarms를 호출한다")
        fun `Runnable 실행 시 alarmService 호출`() {
            val now = LocalDateTime.now()
            val event = createEvent(id = 1L, startAt = now.plusDays(1).plusHours(10))
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val capturedRunnables = mutableListOf<Runnable>()
            every { taskScheduler.schedule(capture(capturedRunnables), any<Instant>()) } returns mockk()

            scheduler.createDailyAlarms()

            assertEquals(1, capturedRunnables.size)
            capturedRunnables[0].run()

            verify(exactly = 1) { alarmService.createAlarms(AlarmType.EVENT_START, 1L) }
        }

        @Test
        @DisplayName("스케줄된 Runnable에서 DataIntegrityViolationException 발생 시 예외를 삼킨다")
        fun `Runnable에서 DataIntegrityViolationException은 무시된다`() {
            val now = LocalDateTime.now()
            val event = createEvent(id = 1L, startAt = now.plusDays(1).plusHours(10))
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val capturedRunnables = mutableListOf<Runnable>()
            every { taskScheduler.schedule(capture(capturedRunnables), any<Instant>()) } returns mockk()
            every { alarmService.createAlarms(AlarmType.EVENT_START, 1L) } throws
                DataIntegrityViolationException("Duplicate entry")

            scheduler.createDailyAlarms()
            capturedRunnables[0].run()
        }

        @Test
        @DisplayName("스케줄된 Runnable에서 예상치 못한 예외 발생 시에도 예외가 전파되지 않는다 (catch-all)")
        fun `Runnable에서 다른 예외도 catch-all로 처리된다`() {
            val now = LocalDateTime.now()
            val event = createEvent(id = 1L, startAt = now.plusDays(1).plusHours(10))
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)
            val capturedRunnables = mutableListOf<Runnable>()
            every { taskScheduler.schedule(capture(capturedRunnables), any<Instant>()) } returns mockk()
            every { alarmService.createAlarms(AlarmType.EVENT_START, 1L) } throws
                RuntimeException("DB connection lost")

            scheduler.createDailyAlarms()

            // catch-all이 있으므로 예외가 전파되지 않아야 한다
            capturedRunnables[0].run()
        }
    }

    @Nested
    @DisplayName("중복 스케줄 등록 시나리오")
    inner class DuplicateScheduleTests {

        @Test
        @DisplayName("createDailyAlarms를 2번 호출해도 같은 이벤트에 대해 Runnable이 1개만 등록되어야 한다")
        fun `중복 호출 시 동일 이벤트에 Runnable 1개만 등록`() {
            val now = LocalDateTime.now()
            val event = createEvent(id = 1L, startAt = now.plusDays(1).plusHours(10))
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            scheduler.createDailyAlarms()
            scheduler.createDailyAlarms()

            verify(exactly = 1) { taskScheduler.schedule(any<Runnable>(), any<Instant>()) }
        }

        @Test
        @DisplayName("createDailyAlarms를 2번 호출해도 alarmService는 이벤트당 1번만 호출되어야 한다")
        fun `중복 호출해도 Runnable 실행 시 createAlarms 1번만 호출`() {
            val now = LocalDateTime.now()
            val event = createEvent(id = 1L, startAt = now.plusDays(1).plusHours(10))
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)
            val capturedRunnables = mutableListOf<Runnable>()
            every { taskScheduler.schedule(capture(capturedRunnables), any<Instant>()) } returns mockk()
            scheduler.createDailyAlarms()
            scheduler.createDailyAlarms()

            capturedRunnables.forEach { it.run() }

            verify(exactly = 1) { alarmService.createAlarms(AlarmType.EVENT_START, 1L) }
        }
    }

    @Nested
    @DisplayName("동시성 안전성 (Thread Safety)")
    inner class ThreadSafetyTests {

        @Test
        @DisplayName("여러 스레드가 동시에 createDailyAlarms를 호출해도 같은 이벤트에 Runnable이 1개만 등록된다")
        fun `동시 호출 시 스케줄 중복 등록 방지`() {
            val now = LocalDateTime.now()
            val event = createEvent(id = 1L, startAt = now.plusDays(1).plusHours(10))
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns listOf(event)

            val threadCount = 10
            val startLatch = CountDownLatch(1)
            val doneLatch = CountDownLatch(threadCount)
            val executor = Executors.newFixedThreadPool(threadCount)
            val errorCount = AtomicInteger(0)

            repeat(threadCount) {
                executor.submit {
                    try {
                        startLatch.await()
                        scheduler.createDailyAlarms()
                    } catch (e: Exception) {
                        errorCount.incrementAndGet()
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }

            startLatch.countDown()
            doneLatch.await()
            executor.shutdown()

            assertEquals(0, errorCount.get(), "에러 없이 완료되어야 한다")
            verify(exactly = 1) { taskScheduler.schedule(any<Runnable>(), any<Instant>()) }
        }

        @Test
        @DisplayName("여러 스레드가 동시 호출해도 예약한 행사 기록이 손상되지 않는다")
        fun `동시 호출 시 내부 상태 무결성 유지`() {
            val now = LocalDateTime.now()
            val events = (1L..5L).map { id ->
                createEvent(id = id, startAt = now.plusDays(1).plusHours(10))
            }
            every { eventRepository.findEventsByDateField("START_AT", any(), any()) } returns events

            val threadCount = 10
            val startLatch = CountDownLatch(1)
            val doneLatch = CountDownLatch(threadCount)
            val executor = Executors.newFixedThreadPool(threadCount)
            val scheduleCount = AtomicInteger(0)

            every { taskScheduler.schedule(any<Runnable>(), any<Instant>()) } answers {
                scheduleCount.incrementAndGet()
                mockk()
            }

            repeat(threadCount) {
                executor.submit {
                    try {
                        startLatch.await()
                        scheduler.createDailyAlarms()
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }

            startLatch.countDown()
            doneLatch.await()
            executor.shutdown()

            assertEquals(
                5, scheduleCount.get(),
                "5개 이벤트에 대해 정확히 5개의 스케줄만 등록되어야 한다 (actual: ${scheduleCount.get()})"
            )
        }
    }
}
