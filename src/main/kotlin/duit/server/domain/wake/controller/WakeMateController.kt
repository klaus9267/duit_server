package duit.server.domain.wake.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.wake.dto.WakeMateResponse
import duit.server.domain.wake.dto.WakeNudgeRequest
import duit.server.domain.wake.service.WakeMateService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("api/v1/wake/mates")
@Tag(name = "Wake Mate", description = "같은 날 같은 근무라 같이 일어나는 사람")
class WakeMateController(
    private val wakeMateService: WakeMateService,
) {

    @GetMapping
    @Operation(
        summary = "같이 일어나는 사람",
        description = "3명까지. 병동 사람이 먼저고 그다음이 친구다. 내가 그날 일하지 않거나 '같이 일어나기' 를 껐으면 비어 있고, 지난 날도 비어 있다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getMates(
        @Parameter(description = "근무 날짜", example = "2026-12-28")
        @RequestParam dutyDate: LocalDate,
    ): List<WakeMateResponse> = wakeMateService.getMates(dutyDate)

    @PostMapping("/nudge")
    @Operation(
        summary = "깨우기",
        description = "아직 답이 없는 사람의 폰을 한 번 더 울린다. 1분 안에 다시 눌러도 204 지만 더 울리지는 않는다. " +
            "같이 일어나는 사람이 아니면 404, 이미 일어났거나 깨울 수 없으면 409",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun nudge(@RequestBody request: WakeNudgeRequest) = wakeMateService.nudge(request)
}
