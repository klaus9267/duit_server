package duit.server.domain.deadline.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.deadline.dto.DeadlineAlarmSettingsRequest
import duit.server.domain.deadline.dto.DeadlineAlarmSettingsResponse
import duit.server.domain.deadline.dto.UpcomingDeadlineAlarmResponse
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import duit.server.domain.deadline.repository.DeadlineAlarmSettingsRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 로그인한 사용자의 마감 알림 설정과 다음에 올 알림 */
@Service
@Transactional(readOnly = true)
class DeadlineAlarmSettingsService(
    private val settingsRepository: DeadlineAlarmSettingsRepository,
    private val planner: DeadlineAlarmPlanner,
    private val securityUtil: SecurityUtil,
) {

    fun getSettings(): DeadlineAlarmSettingsResponse = DeadlineAlarmSettingsResponse.from(
        settingsRepository.findByIdOrNull(securityUtil.getCurrentUserId())?.toPreference() ?: DeadlineAlarmPreference.DEFAULT
    )

    @Transactional
    fun updateSettings(request: DeadlineAlarmSettingsRequest): DeadlineAlarmSettingsResponse {
        val preference = request.toPreference()
        settingsRepository.upsert(
            userId = securityUtil.getCurrentUserId(),
            weekBefore = 7 in preference.daysBefore,
            threeDaysBefore = 3 in preference.daysBefore,
            dayBefore = 1 in preference.daysBefore,
            sameDay = 0 in preference.daysBefore,
            alarmHour = preference.hour,
            applicationStart = preference.applicationStart,
            postingChanged = preference.postingChanged,
            updatedAt = LocalDateTime.now(),
        )
        return DeadlineAlarmSettingsResponse.from(preference)
    }

    fun getUpcoming(size: Int): List<UpcomingDeadlineAlarmResponse> {
        require(size in 1..MAX_UPCOMING_SIZE) { "size 는 1~$MAX_UPCOMING_SIZE 사이여야 합니다" }
        return planner.findUpcoming(securityUtil.getCurrentUserId(), LocalDateTime.now(), size)
            .map { (alarm, label) -> UpcomingDeadlineAlarmResponse.of(alarm, label) }
    }

    companion object {
        private const val MAX_UPCOMING_SIZE = 20
    }
}
