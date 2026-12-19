package duit.server.domain.subscription.service.factory

import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.dto.SubscriptionTargetVolunteerOrganization
import duit.server.domain.subscription.dto.VolunteerOrganizationSubscriptionResponse
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.SubscriptionFactory
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerEligibility
import duit.server.domain.volunteer.repository.VolunteerOrganizationRepository
import org.springframework.stereotype.Component

@Component
class VolunteerOrganizationSubscriptionFactory(
    private val organizationRepository: VolunteerOrganizationRepository,
    private val subscriptionRepository: SubscriptionRepository,
) : SubscriptionFactory {

    override val type = SubscriptionType.VOLUNTEER_ORGANIZATION

    override fun create(user: User, request: SubscriptionCreateRequest): Subscription {
        val organizationId = request.volunteerOrganizationId
            ?: throw IllegalArgumentException("VOLUNTEER_ORGANIZATION 구독에는 volunteerOrganizationId 가 필요합니다")
        val organization = organizationRepository.findByIdOrThrow(organizationId)
        require(!subscriptionRepository.existsByUserIdAndTypeAndVolunteerOrganizationId(user.id!!, type, organizationId)) {
            "이미 해당 기관을 구독 중입니다"
        }
        return Subscription(
            user = user,
            type = type,
            volunteerOrganization = organization,
            eligibility = request.eligibility ?: VolunteerEligibility.ALL,
        )
    }

    override fun toResponse(subscription: Subscription): SubscriptionResponse {
        val organization = subscription.volunteerOrganization!!
        return VolunteerOrganizationSubscriptionResponse(
            id = subscription.id!!,
            volunteerOrganization = SubscriptionTargetVolunteerOrganization(organization.id!!, organization.name),
            eligibility = subscription.eligibility!!,
            createdAt = subscription.createdAt,
        )
    }
}
