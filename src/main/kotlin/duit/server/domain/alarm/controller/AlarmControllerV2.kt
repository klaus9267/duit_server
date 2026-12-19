package duit.server.domain.alarm.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.alarm.dto.AlarmPaginationParam
import duit.server.domain.alarm.dto.AlarmResponseV2
import duit.server.domain.alarm.service.AlarmService
import duit.server.domain.common.dto.pagination.PageResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v2/alarms")
@Tag(name = "Alarm V2", description = "알림 V2 — 이벤트/채용공고 폴리모픽 응답")
class AlarmControllerV2(
    private val alarmService: AlarmService,
) {

    @GetMapping
    @Operation(
        summary = "알림 목록 조회 (V2)",
        description = """
현재 인증 사용자의 알림을 페이징하여 반환한다.
**이벤트 알림 + 채용공고 알림 모두 포함** (V1 은 이벤트 전용).

**응답 (200 OK):** [PageResponse]<[AlarmResponseV2]>. 각 알람은 다음 구조:
- id, isRead, createdAt
- type: [AlarmType] — 알림 발생 사유
  - 북마크 기반: EVENT_START / RECRUITMENT_START / RECRUITMENT_END
  - 구독 기반: EVENT_SUBSCRIPTION_KEYWORD / _HOST / _TYPE, JOB_SUBSCRIPTION_KEYWORD / _COMPANY
  - 봉사 (includeVolunteer=true 일 때만): VOLUNTEER_SUBSCRIPTION_ORGANIZATION / _KEYWORD / _REGION,
    VOLUNTEER_RECRUITMENT_END (북마크한 봉사 마감 하루 전), VOLUNTEER_RECRUITMENT_START (북마크한 봉사가 다시 열림)
- target: [AlarmTargetResponse] sealed (oneOf):
  - targetType=EVENT        → event: EventResponse (행사 정보)
  - targetType=JOB_POSTING  → jobPosting: JobPostingResponse (채용공고 정보)
  - targetType=VOLUNTEER_PROGRAM → volunteerProgram: VolunteerSummaryResponse (봉사 카드, includeVolunteer=true 일 때만)

봉사 알람은 includeVolunteer=true 로 요청한 경우에만 준다 (기존 앱은 모르는 대상의 알람을 그리지 못한다).

**예외:**
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getAlarms(
        @Valid @ParameterObject
        param: AlarmPaginationParam,
        @Parameter(description = "봉사 알람도 함께 받는다 (기본 false)")
        @RequestParam(defaultValue = "false") includeVolunteer: Boolean,
    ): PageResponse<AlarmResponseV2> = alarmService.getAlarmsV2(param, includeVolunteer)
}
