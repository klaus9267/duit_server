package duit.server.domain.subscription.service.factory

import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.dto.VolunteerRegionSubscriptionResponse
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.SubscriptionFactory
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerEligibility
import org.springframework.stereotype.Component

/** 지역 구독. 시군구를 고르면 그 시군구만, 안 고르면 시도 전체. 같은 지역을 두 번 구독할 수 없다 */
@Component
class VolunteerRegionSubscriptionFactory(
    private val subscriptionRepository: SubscriptionRepository,
) : SubscriptionFactory {

    override val type = SubscriptionType.VOLUNTEER_REGION

    override fun create(user: User, request: SubscriptionCreateRequest): Subscription {
        val region = request.region ?: throw IllegalArgumentException("VOLUNTEER_REGION 구독에는 region 이 필요합니다")
        val sigungu = request.sigungu?.trim()?.takeIf(String::isNotEmpty)
        val duplicated = subscriptionRepository.findAllByUserIdAndTypeOrderByIdDesc(user.id!!, type)
            .any { it.region == region && it.sigungu == sigungu }
        require(!duplicated) { "이미 해당 지역을 구독 중입니다" }
        return Subscription(
            user = user,
            type = type,
            region = region,
            sigungu = sigungu,
            eligibility = request.eligibility ?: VolunteerEligibility.ALL,
        )
    }

    override fun toResponse(subscription: Subscription): SubscriptionResponse =
        VolunteerRegionSubscriptionResponse(
            id = subscription.id!!,
            region = subscription.region!!,
            sigungu = subscription.sigungu,
            eligibility = subscription.eligibility!!,
            createdAt = subscription.createdAt,
        )
}
