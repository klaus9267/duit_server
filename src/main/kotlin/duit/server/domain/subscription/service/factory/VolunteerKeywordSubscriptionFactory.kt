package duit.server.domain.subscription.service.factory

import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.dto.VolunteerKeywordSubscriptionResponse
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.SubscriptionFactory
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerEligibility
import org.springframework.stereotype.Component

@Component
class VolunteerKeywordSubscriptionFactory(
    private val subscriptionRepository: SubscriptionRepository,
) : SubscriptionFactory {

    override val type = SubscriptionType.VOLUNTEER_KEYWORD

    override fun create(user: User, request: SubscriptionCreateRequest): Subscription {
        val keyword = KeywordSubscriptionRules.validate(user, type, request.keyword, subscriptionRepository)
        return Subscription(user = user, type = type, keyword = keyword, eligibility = request.eligibility ?: VolunteerEligibility.ALL)
    }

    override fun toResponse(subscription: Subscription): SubscriptionResponse =
        VolunteerKeywordSubscriptionResponse(
            id = subscription.id!!,
            keyword = subscription.keyword!!,
            eligibility = subscription.eligibility!!,
            createdAt = subscription.createdAt,
        )
}
