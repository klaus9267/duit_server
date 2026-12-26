package duit.server.application.scheduler

import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.service.AlarmService
import duit.server.domain.event.entity.EventDate
import duit.server.domain.event.repository.EventRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.annotation.Profile
import org.springframework.context.event.EventListener
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.scheduling.TaskScheduler
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 북마크한 행사가 시작하기 하루 전에 알린다. 알리는 시각이 행사마다 달라서 그날 보낼 것을 새벽에 예약해 둔다.
 * 모집 시작·마감은 채용공고·봉사와 함께 마감 알림([DeadlineAlarmScheduler])이 맡는다.
 */
@Component
@EnableScheduling
@Profile("prod")
class EventAlarmScheduler(
    private val eventRepository: EventRepository,
    private val alarmService: AlarmService,
    private val taskScheduler: TaskScheduler
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val scheduledEventIds = mutableSetOf<Long>()
    private var lastScheduledDate: LocalDate? = null
    private val zoneId = ZoneId.of("Asia/Seoul")

    // 매일 새벽 4시에 당일 알람 스케줄 등록
    @Scheduled(cron = "0 0 4 * * *")
    fun createDailyAlarms() {
        synchronized(this) {
            val today = LocalDate.now()
            if (lastScheduledDate != today) {
                scheduledEventIds.clear()
                lastScheduledDate = today
            }
            scheduleStartAlarms()
        }
    }

    @EventListener(ApplicationReadyEvent::class)
    fun onApplicationReady() {
        createDailyAlarms()
    }

    private fun scheduleStartAlarms() {
        val tomorrow = LocalDateTime.now().plusDays(1)
        val nextDay = tomorrow.plusDays(1)
        val events = eventRepository.findEventsByDateField(EventDate.START_AT.name, tomorrow, nextDay)

        events.forEach { event ->
            val startAt = event.startAt ?: return@forEach
            if (!scheduledEventIds.add(event.id!!)) return@forEach

            val alarmTime = calculateAlarmTime(startAt)

            if (alarmTime.isAfter(LocalDateTime.now())) {
                val instant: Instant = alarmTime.atZone(zoneId).toInstant()

                taskScheduler.schedule({
                    try {
                        alarmService.createAlarms(AlarmType.EVENT_START, event.id!!)
                    } catch (_: DataIntegrityViolationException) {
                        log.debug("알람 중복 생성 무시 - eventId: {} (동시 스케줄 실행)", event.id)
                    } catch (e: Exception) {
                        log.error("알람 생성 실패 - eventId: {}", event.id, e)
                    }
                }, instant)
            }
        }
    }

    private fun calculateAlarmTime(startAt: LocalDateTime): LocalDateTime {
        val startTime = startAt.toLocalTime()

        return when {
            startTime >= LocalTime.of(20, 0) || startTime <= LocalTime.of(7, 0) ->
                startAt.toLocalDate().minusDays(1).atTime(20, 0)
            else -> startAt.minusDays(1)
        }
    }
}
