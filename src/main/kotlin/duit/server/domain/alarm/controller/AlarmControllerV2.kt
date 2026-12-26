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
현재 인증 사용자의 알림을 올라온 때 순으로 페이징하여 반환한다.
**이벤트 알림 + 채용공고 알림 모두 포함** (V1 은 이벤트 전용).

**응답 (200 OK):** [PageResponse]<[AlarmResponseV2]>. 각 알람은 다음 구조:
- id, isRead, createdAt
- type: [AlarmType] — 알림 발생 사유
  - 북마크 기반: EVENT_START / RECRUITMENT_START / RECRUITMENT_END
  - 구독 기반: EVENT_SUBSCRIPTION_KEYWORD / _HOST / _TYPE, JOB_SUBSCRIPTION_KEYWORD / _COMPANY
  - 봉사 (includeVolunteer=true 일 때만): VOLUNTEER_SUBSCRIPTION_ORGANIZATION / _KEYWORD / _REGION,
    VOLUNTEER_RECRUITMENT_END (북마크한 봉사 마감), VOLUNTEER_RECRUITMENT_START (북마크한 봉사의 모집 시작·다시 열림)
  - 그 밖 (includeAll=true 일 때만): JOB_RECRUITMENT_END (북마크한 채용공고 마감), JOB_RECRUITMENT_START (접수 시작),
    JOB_CHANGED (북마크한 채용공고의 마감·지원 자격이 바뀜), EVENT_CHANGED (북마크한 행사의 모집 마감일이 바뀜)
- target: [AlarmTargetResponse] sealed (oneOf):
  - targetType=EVENT        → event: EventResponse (행사 정보)
  - targetType=JOB_POSTING  → jobPosting: JobPostingResponse (채용공고 정보)
  - targetType=VOLUNTEER_PROGRAM → volunteerProgram: VolunteerSummaryResponse (봉사 카드)
  - null → 글만 있는 알림 (includeAll=true 일 때만)
- title, body: 알림함에 그대로 보여 줄 글 (nullable)
- link: 대상이 없는 알림을 눌렀을 때 앱에서 열 곳 (nullable)

**어떤 종류를 주나:** 앱이 모르는 종류를 그리지 못하는 일이 없도록, 앱이 그릴 수 있다고 알린 종류만 준다.
- 기본: 행사와 채용 구독 알림. 이렇게 부르는 앱은 행사의 모집 시작·마감을 늘 "내일" 이라고 적으므로 마감 하루 전에 올린 것만 준다
- includeVolunteer=true: 봉사 알림도
- includeAll=true: 앞으로 더할 종류까지 모두. 앱이 모르는 type 이면 title·body 를 그대로 보여 준다 (앞으로 더하는 종류는 항상 title 을 채운다)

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
        @Parameter(description = "모든 종류의 알람을 받는다 (기본 false). 모르는 종류를 title·body 로 보여 줄 수 있는 앱만 보낸다")
        @RequestParam(defaultValue = "false") includeAll: Boolean,
    ): PageResponse<AlarmResponseV2> = alarmService.getAlarmsV2(param, includeVolunteer, includeAll)
}
