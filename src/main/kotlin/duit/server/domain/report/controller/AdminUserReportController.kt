package duit.server.domain.report.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.common.dto.pagination.PageResponse
import duit.server.domain.report.dto.UserReportHandleRequest
import duit.server.domain.report.dto.UserReportPaginationParam
import duit.server.domain.report.dto.UserReportResponse
import duit.server.domain.report.service.UserReportService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/admin/user-reports")
@Tag(name = "Admin User Report", description = "사람 신고 확인 (관리자)")
class AdminUserReportController(
    private val userReportService: UserReportService,
) {

    @GetMapping
    @Operation(summary = "신고 목록", description = "status=RECEIVED 로 아직 확인하지 않은 것만 볼 수 있다")
    @RequireAdmin
    @ResponseStatus(HttpStatus.OK)
    fun getReports(@Valid @ParameterObject param: UserReportPaginationParam): PageResponse<UserReportResponse> =
        userReportService.getReports(param)

    @PatchMapping("/{reportId}")
    @Operation(summary = "신고 처리", description = "신고한 사람에게 결과를 알린다. 이미 처리한 신고면 409")
    @RequireAdmin
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun handleReport(@PathVariable reportId: Long, @Valid @RequestBody request: UserReportHandleRequest) =
        userReportService.handle(reportId, request)
}
