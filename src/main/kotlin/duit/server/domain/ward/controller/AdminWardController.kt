package duit.server.domain.ward.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.ward.dto.AdminWardResponse
import duit.server.domain.ward.dto.WardOptOutRequest
import duit.server.domain.ward.dto.WardOptOutResponse
import duit.server.domain.ward.service.AdminWardService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/admin/wards")
@Tag(name = "Admin Ward", description = "병동 관리 (관리자)")
class AdminWardController(
    private val adminWardService: AdminWardService,
) {

    @GetMapping
    @Operation(summary = "병동 찾기", description = "병원이나 병동 이름에 keyword 가 들어간 병동. 50개까지 준다")
    @RequireAdmin
    @ResponseStatus(HttpStatus.OK)
    fun searchWards(
        @Parameter(example = "가나대학교병원")
        @RequestParam keyword: String,
    ): List<AdminWardResponse> = adminWardService.search(keyword)

    @PutMapping("/{wardId}/opt-outs")
    @Operation(
        summary = "근무표에서 사람 빼기",
        description = "듀잇을 쓰지 않는 사람이 빼 달라고 하면 부른다. 올라온 근무표에서 그 줄을 지우고, 다음에 올라와도 저장하지 않는다. " +
            "그 이름으로 들어온 회원이 있으면 409 다. 그 사람은 앱에서 병동을 나가면 된다",
    )
    @RequireAdmin
    @ResponseStatus(HttpStatus.OK)
    fun updateOptOut(@PathVariable wardId: Long, @Valid @RequestBody request: WardOptOutRequest): WardOptOutResponse =
        adminWardService.updateOptOut(wardId, request)
}
