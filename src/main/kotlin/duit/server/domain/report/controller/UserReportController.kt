package duit.server.domain.report.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.report.dto.UserReportRequest
import duit.server.domain.report.service.UserReportService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/user-reports")
@Tag(name = "User Report", description = "사람 신고")
class UserReportController(
    private val userReportService: UserReportService,
) {

    @PostMapping
    @Operation(
        summary = "신고하고 차단하기",
        description = "차단도 함께 한다. 상대에게 알리지 않는다. 관리자가 확인하면 결과를 알림으로 보낸다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun report(@Valid @RequestBody request: UserReportRequest) = userReportService.report(request)
}
