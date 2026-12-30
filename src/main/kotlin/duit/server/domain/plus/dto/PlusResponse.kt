package duit.server.domain.plus.dto

import duit.server.domain.plus.entity.PlusStatus
import duit.server.domain.plus.entity.PlusStore
import duit.server.domain.plus.entity.PlusSubscription
import duit.server.domain.plus.service.PlusPlan
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

data class PlusResponse(
    @field:Schema(description = "지금 듀잇 플러스를 쓰는지", example = "true")
    val plus: Boolean,

    @field:Schema(description = "내 소품 칸 수. 넘게 만들어 둔 소품은 그대로 두고 새로 만들 때만 칸을 비운다", example = "20")
    val itemSlots: Int,

    @field:Schema(description = "듀잇 AI 에게 하루에 물을 수 있는 횟수", example = "60")
    val dailyQuestions: Int,

    @field:Schema(description = "쓰고 있거나 결제가 밀린 구독. 없으면 null")
    val subscription: PlusSubscriptionResponse?,
) {
    companion object {
        fun of(plan: PlusPlan, subscription: PlusSubscription?) = PlusResponse(
            plus = plan.isPlus,
            itemSlots = plan.itemSlots,
            dailyQuestions = plan.dailyQuestions,
            subscription = subscription?.let(PlusSubscriptionResponse::from),
        )
    }
}

data class PlusSubscriptionResponse(
    @field:Schema(description = "산 곳. GIFT 는 듀잇이 준 것이라 스토어의 구독 관리에 나오지 않는다", example = "APPLE")
    val store: PlusStore,

    @field:Schema(
        description = "ACTIVE = 쓰는 중, GRACE_PERIOD = 결제하지 못했지만 스토어가 다시 해 보는 동안 쓰는 중, " +
            "ON_HOLD = 결제하지 못했거나 잠시 멈춰서 쓸 수 없음, ENDED = 끝남",
        example = "ACTIVE",
    )
    val status: PlusStatus,

    @field:Schema(description = "expiresAt 에 다시 결제한다. false 면 그때 끝난다", example = "true")
    val autoRenews: Boolean,

    @field:Schema(description = "이번 기간이 끝나는 때. autoRenews 면 다음 결제일이다", example = "2027-02-01T09:30:00")
    val expiresAt: LocalDateTime,
) {
    companion object {
        fun from(subscription: PlusSubscription) = PlusSubscriptionResponse(
            store = subscription.store,
            status = subscription.status,
            autoRenews = subscription.autoRenews,
            expiresAt = subscription.expiresAt,
        )
    }
}
