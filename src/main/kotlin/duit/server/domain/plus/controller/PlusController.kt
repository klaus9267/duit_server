package duit.server.domain.plus.controller

import duit.server.application.common.RequireAuth
import duit.server.application.security.SecurityUtil
import duit.server.domain.plus.config.PlusProperties
import duit.server.domain.plus.dto.PlusPlanResponse
import duit.server.domain.plus.dto.PlusPlansResponse
import duit.server.domain.plus.dto.PlusProductResponse
import duit.server.domain.plus.dto.PlusPurchaseRequest
import duit.server.domain.plus.dto.PlusResponse
import duit.server.domain.plus.service.PlusPlanService
import duit.server.domain.plus.service.PlusSubscriptionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/plus")
@Tag(name = "Plus", description = "듀잇 플러스. 앱과의 약속은 저장소의 `rules/plus.md` 에 있다")
class PlusController(
    private val plusPlanService: PlusPlanService,
    private val plusSubscriptionService: PlusSubscriptionService,
    private val plusProperties: PlusProperties,
    private val securityUtil: SecurityUtil,
) {

    @GetMapping
    @Operation(summary = "내 플랜", description = "지금 쓸 수 있는 만큼과 구독. 구독이 없어도 200 이다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getPlus(): PlusResponse = plusPlanService.getPlus(securityUtil.getCurrentUserId())

    @GetMapping("/plans")
    @Operation(summary = "무료와 플러스의 차이", description = "로그인하지 않아도 볼 수 있다")
    @ResponseStatus(HttpStatus.OK)
    fun getPlans(): PlusPlansResponse = PlusPlansResponse(
        free = PlusPlanResponse.from(plusPlanService.free),
        plus = PlusPlanResponse.from(plusPlanService.plus),
        products = plusSubscriptionService.openStores.map { PlusProductResponse(it, plusProperties.productId) },
    )

    @PostMapping("/purchases")
    @Operation(
        summary = "산 구독 등록, 구독 복원",
        description = "스토어가 앱에 준 구매를 그때마다 보낸다. 같은 구매를 여러 번 보내도 된다. 200 을 받은 뒤에 스토어에 구매를 마쳤다고 한다. " +
            "이미 끝난 구독이면 200 과 `plus: false`, 다른 듀잇 계정에서 쓰고 있으면 409 PLUS_LINKED_TO_OTHER, " +
            "스토어에 확인하지 못했으면 503 PLUS_STORE_UNAVAILABLE",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun register(@Valid @RequestBody request: PlusPurchaseRequest): PlusResponse {
        val userId = securityUtil.getCurrentUserId()
        plusSubscriptionService.register(userId, request.store, request.verificationData, move = request.restore)
        return plusPlanService.getPlus(userId)
    }
}
