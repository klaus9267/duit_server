package duit.server.domain.deadline.repository

import duit.server.domain.deadline.entity.DeadlineAlarmSettings
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface DeadlineAlarmSettingsRepository : JpaRepository<DeadlineAlarmSettings, Long> {

    /** 없으면 만들고 있으면 고친다. 스위치를 누를 때마다 저장해 요청이 겹치므로, 읽은 뒤 넣지 않고 한 문장으로 한다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        nativeQuery = true,
        value = """
        INSERT INTO deadline_alarm_settings (
            user_id, week_before, three_days_before, day_before, same_day,
            alarm_hour, application_start, posting_changed, updated_at
        ) VALUES (
            :userId, :weekBefore, :threeDaysBefore, :dayBefore, :sameDay,
            :alarmHour, :applicationStart, :postingChanged, :updatedAt
        )
        ON DUPLICATE KEY UPDATE
            week_before = :weekBefore,
            three_days_before = :threeDaysBefore,
            day_before = :dayBefore,
            same_day = :sameDay,
            alarm_hour = :alarmHour,
            application_start = :applicationStart,
            posting_changed = :postingChanged,
            updated_at = :updatedAt
        """,
    )
    fun upsert(
        @Param("userId") userId: Long,
        @Param("weekBefore") weekBefore: Boolean,
        @Param("threeDaysBefore") threeDaysBefore: Boolean,
        @Param("dayBefore") dayBefore: Boolean,
        @Param("sameDay") sameDay: Boolean,
        @Param("alarmHour") alarmHour: Int,
        @Param("applicationStart") applicationStart: Boolean,
        @Param("postingChanged") postingChanged: Boolean,
        @Param("updatedAt") updatedAt: LocalDateTime,
    ): Int
}
