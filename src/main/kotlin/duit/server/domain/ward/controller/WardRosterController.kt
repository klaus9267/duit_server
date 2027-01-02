package duit.server.domain.ward.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.ward.dto.WardRosterRequest
import duit.server.domain.ward.dto.WardRosterResponse
import duit.server.domain.ward.service.WardRosterService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.YearMonth

@RestController
@RequestMapping("api/v1/ward/rosters")
@Tag(name = "Ward Roster", description = "병동의 한 달 근무표. 사진은 폰에서만 읽고 서버에는 읽은 글자만 보낸다")
class WardRosterController(
    private val wardRosterService: WardRosterService,
) {

    @GetMapping("/{month}")
    @Operation(
        summary = "병동의 한 달 근무 보기",
        description = "들어온 사람은 자기 달력의 근무가, 아직 들어오지 않은 사람은 가린 이름과 근무표의 근무가 보인다. " +
            "‘오늘 누가 일해요’ 도 이 값으로 그린다. 근무표가 올라오지 않은 달이면 uploadedAt 이 null 이다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getRoster(
        @Parameter(example = "2027-01")
        @PathVariable month: YearMonth,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
    ): WardRosterResponse = wardRosterService.get(month, me)

    @PutMapping("/{month}")
    @Operation(
        summary = "병동 근무표 올리기",
        description = "이미 있으면 통째로 바꾼다. 들어온 사람들의 달력도 새 근무표에 맞춰지고, 따로 고친 날은 그대로 둔다. " +
            "올릴 수 없는 사람이면 403, 아직 서버가 준비되지 않았으면 503 (FEATURE_NOT_READY)",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun uploadRoster(
        @Parameter(example = "2027-01")
        @PathVariable month: YearMonth,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
        @Valid @RequestBody request: WardRosterRequest,
    ): WardRosterResponse = wardRosterService.upload(month, request, me)

    @DeleteMapping("/{month}")
    @Operation(
        summary = "병동 근무표 지우기",
        description = "올린 사람과 병동을 맡은 사람만 지운다. 달력에서 근무표를 따르던 날이 비고, 따로 고친 날은 남는다. 이미 없어도 204",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteRoster(
        @Parameter(example = "2027-01")
        @PathVariable month: YearMonth,
        @Parameter(description = MY_WARD) @RequestParam me: Long?,
    ) = wardRosterService.delete(month, me)
}
