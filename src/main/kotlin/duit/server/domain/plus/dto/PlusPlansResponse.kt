package duit.server.domain.plus.dto

import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.service.PlusPlan
import io.swagger.v3.oas.annotations.media.Schema

data class PlusPlansResponse(
    @field:Schema(description = "무료로 쓸 수 있는 만큼")
    val free: PlusPlanResponse,

    @field:Schema(description = "듀잇 플러스로 쓸 수 있는 만큼")
    val plus: PlusPlanResponse,

    @field:Schema(description = "스토어마다 파는 상품. 없는 스토어에서는 아직 팔지 않으므로 사는 버튼을 숨긴다")
    val products: List<PlusProductResponse>,
)

data class PlusPlanResponse(
    @field:Schema(description = "내 소품 칸 수", example = "20")
    val itemSlots: Int,

    @field:Schema(description = "듀잇 AI 에게 하루에 물을 수 있는 횟수", example = "60")
    val dailyQuestions: Int,
) {
    companion object {
        fun from(plan: PlusPlan) = PlusPlanResponse(plan.itemSlots, plan.dailyQuestions)
    }
}

data class PlusProductResponse(
    @field:Schema(description = "파는 곳", example = "APPLE")
    val store: PlusStore,

    @field:Schema(description = "그 스토어에 등록한 상품 ID. 가격은 스토어에서 받는다", example = "duit_plus_monthly")
    val productId: String,
)
