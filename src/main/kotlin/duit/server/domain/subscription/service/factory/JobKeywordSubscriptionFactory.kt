package duit.server.domain.subscription.service.factory

import duit.server.domain.subscription.dto.JobKeywordSubscriptionResponse
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.SubscriptionFactory
import duit.server.domain.user.entity.User
import org.springframework.stereotype.Component

@Component
class JobKeywordSubscriptionFactory(
    private val subscriptionRepository: SubscriptionRepository,
) : SubscriptionFactory {

    override val type = SubscriptionType.JOB_KEYWORD

    override fun create(user: User, request: SubscriptionCreateRequest): Subscription {
        val keyword = KeywordSubscriptionRules.validate(user, type, request.keyword, subscriptionRepository)
        return Subscription(user = user, type = type, keyword = keyword)
    }

    override fun toResponse(subscription: Subscription): SubscriptionResponse =
        JobKeywordSubscriptionResponse(
            id = subscription.id!!,
            keyword = subscription.keyword!!,
            createdAt = subscription.createdAt,
        )
}
