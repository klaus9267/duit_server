package duit.server.domain.deadline.dto

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.deadline.service.DeadlineAlarmKind
import duit.server.domain.deadline.service.DeadlineAlarmTexts
import duit.server.domain.deadline.service.PlannedAlarm
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "다음에 올 마감 알림")
data class UpcomingDeadlineAlarmResponse(
    @field:Schema(description = "알림이 오는 때", example = "2026-12-27T09:00:00")
    val at: LocalDateTime,

    @field:Schema(
        description = "DEADLINE(마감 며칠 전·당일), APPLICATION_START(접수 시작). " +
            "지원한 곳은 DOCUMENT_RESULT(서류 발표 날), INTERVIEW(면접 전날), FINAL_RESULT(최종 발표 날)",
        example = "DEADLINE",
    )
    val kind: DeadlineAlarmKind,

    @field:Schema(description = "기관 이름(채용공고) 또는 행사·봉사 제목", example = "가람대학교병원")
    val title: String,

    @field:Schema(description = "무엇을 알리는지", example = "채용 마감 3일 전")
    val body: String,

    @field:Schema(description = "눌렀을 때 열 공고")
    val target: UpcomingDeadlineAlarmTarget,
) {
    companion object {
        fun of(alarm: PlannedAlarm, label: DeadlineTargetLabel) = UpcomingDeadlineAlarmResponse(
            at = alarm.at,
            kind = alarm.kind,
            title = label.name,
            body = DeadlineAlarmTexts.summary(alarm),
            target = UpcomingDeadlineAlarmTarget(alarm.target.type, alarm.target.id),
        )
    }
}

@Schema(description = "다음에 올 마감 알림이 가리키는 공고")
data class UpcomingDeadlineAlarmTarget(
    @field:Schema(description = "EVENT, JOB_POSTING, VOLUNTEER_PROGRAM", example = "JOB_POSTING")
    val targetType: AlarmTargetType,

    @field:Schema(description = "행사·채용공고·봉사 카드 ID", example = "42")
    val id: Long,
)
