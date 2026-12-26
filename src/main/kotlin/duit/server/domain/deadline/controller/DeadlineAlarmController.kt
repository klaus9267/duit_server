package duit.server.domain.deadline.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.deadline.dto.DeadlineAlarmSettingsRequest
import duit.server.domain.deadline.dto.DeadlineAlarmSettingsResponse
import duit.server.domain.deadline.dto.UpcomingDeadlineAlarmResponse
import duit.server.domain.deadline.service.DeadlineAlarmSettingsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/deadline-alarms")
@Tag(name = "Deadline Alarm", description = "북마크한 행사·채용공고·봉사의 마감 알림")
class DeadlineAlarmController(
    private val settingsService: DeadlineAlarmSettingsService,
) {

    @GetMapping("settings")
    @Operation(
        summary = "마감 알림 설정 조회",
        description = """
북마크한 행사·채용공고·봉사의 마감을 언제 알릴지. 저장한 적이 없으면 기본값(3일 전·하루 전, 아침 9시, 접수 시작과 공고 변경 알림 켬)을 준다.

알림을 받으려면 회원 설정(PATCH /api/v1/users/settings)의 푸시와 북마크 알림도 켜져 있어야 한다.

**예외:**
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getSettings(): DeadlineAlarmSettingsResponse = settingsService.getSettings()

    @PutMapping("settings")
    @Operation(
        summary = "마감 알림 설정 저장",
        description = """
네 값을 모두 보내 통째로 바꾸고, 저장한 값을 돌려준다. 다음 알림부터 새 설정을 따른다.

- `daysBefore`: 마감 7·3·1·0일 전 중에서 여러 개. 빈 목록이면 마감 알림을 끈다 (접수 시작과 변경 알림은 그대로)
- `hour`: 9, 12, 20 중 하나. 마감 당일 알림은 마감 시각이 이 시각과 같은 시이거나 더 이르면 보내지 않는다
- `applicationStart`: 접수를 시작하는 날 아침 9시 (`hour` 와 상관없다)
- `postingChanged`: 채용공고의 마감·지원 자격이나 행사의 모집 마감일이 바뀌면 바로 (21:00~08:00 에는 아침에 모아서)

**예외:**
- 400 INVALID_REQUEST: 고를 수 없는 날이나 시각
- 400 VALIDATION_FAILED: 빠진 값
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateSettings(
        @Valid @RequestBody request: DeadlineAlarmSettingsRequest,
    ): DeadlineAlarmSettingsResponse = settingsService.updateSettings(request)

    @GetMapping("upcoming")
    @Operation(
        summary = "다음에 올 마감 알림",
        description = """
지금 북마크와 설정으로 앞으로 올 알림을 가까운 것부터 준다. 실제로 보낼 때와 같은 규칙을 쓴다.
푸시나 북마크 알림을 껐으면 빈 목록이다 (캘린더 알림을 켜고 캘린더에 담은 행사는 실제로 알리므로 나온다).

- 공고가 바뀔 때 오는 알림은 미리 알 수 없어 넣지 않는다
- 같은 공고를 여러 출처에서 북마크했으면 한 번만 나온다

**예외:**
- 400 INVALID_REQUEST: size 가 1~20 밖
- 401 UNAUTHORIZED: 인증 없음
        """,
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getUpcoming(
        @Parameter(description = "가져올 개수 (1~20)", example = "5")
        @RequestParam(defaultValue = "5") size: Int,
    ): List<UpcomingDeadlineAlarmResponse> = settingsService.getUpcoming(size)
}
