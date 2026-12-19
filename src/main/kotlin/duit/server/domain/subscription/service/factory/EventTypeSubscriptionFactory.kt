package duit.server.domain.subscription.service.factory

import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.eventtype.service.EventTypeResolver
import duit.server.domain.subscription.dto.EventTypeSubscriptionResponse
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.SubscriptionFactory
import duit.server.domain.user.entity.User
import org.springframework.stereotype.Component

@Component
class EventTypeSubscriptionFactory(
    private val subscriptionRepository: SubscriptionRepository,
    private val eventTypeResolver: EventTypeResolver,
    private val eventTypeCatalog: EventTypeCatalog,
) : SubscriptionFactory {

    override val type = SubscriptionType.EVENT_TYPE

    override fun create(user: User, request: SubscriptionCreateRequest): Subscription {
        val eventType = eventTypeResolver.forSubscription(request.eventTypeCode, request.eventType)
        require(!subscriptionRepository.existsByUserIdAndTypeAndEventType(user.id!!, type, eventType)) {
            "이미 해당 행사 유형을 구독 중입니다"
        }
        return Subscription(user = user, type = type, eventType = eventType)
    }

    override fun toResponse(subscription: Subscription): SubscriptionResponse {
        val code = subscription.eventType!!
        val types = eventTypeCatalog.snapshotContaining(listOf(code))
        return EventTypeSubscriptionResponse(
            id = subscription.id!!,
            eventType = types.legacyCodeOf(code),
            eventTypeCode = code,
            eventTypeName = types.nameOf(code),
            createdAt = subscription.createdAt,
        )
    }
}
