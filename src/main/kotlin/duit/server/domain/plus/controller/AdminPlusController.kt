package duit.server.domain.plus.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.plus.dto.PlusGiftRequest
import duit.server.domain.plus.dto.PlusResponse
import duit.server.domain.plus.service.PlusPlanService
import duit.server.domain.plus.service.PlusSubscriptionWriter
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/admin/plus")
@Tag(name = "Admin Plus", description = "듀잇 플러스 관리 (관리자)")
class AdminPlusController(
    private val plusPlanService: PlusPlanService,
    private val plusSubscriptionWriter: PlusSubscriptionWriter,
) {

    @GetMapping("/users/{userId}")
    @Operation(summary = "회원의 플랜과 구독")
    @RequireAdmin
    @ResponseStatus(HttpStatus.OK)
    fun getPlus(@PathVariable userId: Long): PlusResponse = plusPlanService.getPlus(userId)

    @PutMapping("/gifts/{userId}")
    @Operation(summary = "플러스를 그냥 쓰게 해 주기", description = "이미 준 것이 있으면 기간을 바꾼다. 스토어에서 산 구독은 건드리지 않는다")
    @RequireAdmin
    @ResponseStatus(HttpStatus.OK)
    fun give(@PathVariable userId: Long, @Valid @RequestBody request: PlusGiftRequest): PlusResponse {
        plusSubscriptionWriter.give(userId, request.until)
        return plusPlanService.getPlus(userId)
    }

    @DeleteMapping("/gifts/{userId}")
    @Operation(summary = "준 플러스 거두기")
    @RequireAdmin
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun takeBack(@PathVariable userId: Long) = plusSubscriptionWriter.takeBack(userId)
}
