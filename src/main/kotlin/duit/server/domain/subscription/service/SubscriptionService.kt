package duit.server.domain.subscription.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.subscription.dto.SubscriptionCreateRequest
import duit.server.domain.subscription.dto.SubscriptionResponse
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.user.service.UserService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class SubscriptionService(
    private val factories: List<SubscriptionFactory>,
    private val subscriptionRepository: SubscriptionRepository,
    private val userService: UserService,
    private val securityUtil: SecurityUtil,
) {
    private val factoryByType: Map<SubscriptionType, SubscriptionFactory> =
        factories.associateBy { it.type }

    init {
        val missing = SubscriptionType.entries.toSet() - factoryByType.keys
        check(missing.isEmpty()) { "SubscriptionFactory 누락: $missing" }
    }

    @Transactional
    fun createSubscription(request: SubscriptionCreateRequest): SubscriptionResponse {
        val user = userService.findUserById(securityUtil.getCurrentUserId())
        // 새 행사·공고·봉사마다 모든 구독을 메모리에서 맞춰 보므로 한 사람이 끝없이 늘리지 못하게 한다
        check(subscriptionRepository.countByUserId(user.id!!) < MAX_PER_USER) {
            "맞춤 알림은 ${MAX_PER_USER}개까지 만들 수 있습니다. 쓰지 않는 알림을 지우고 다시 시도해 주세요"
        }
        val factory = factoryByType.getValue(request.type)
        val saved = subscriptionRepository.save(factory.create(user, request))
        return factory.toResponse(saved)
    }

    /** 봉사 구독은 [includeVolunteer] 이거나 type 으로 고른 경우에만 준다 (모르는 type 을 받으면 목록을 버리는 옛 앱) */
    fun getSubscriptions(type: SubscriptionType?, includeVolunteer: Boolean = false): List<SubscriptionResponse> {
        val userId = securityUtil.getCurrentUserId()
        val subscriptions = type
            ?.let { subscriptionRepository.findAllByUserIdAndTypeOrderByIdDesc(userId, it) }
            ?: subscriptionRepository.findAllByUserIdOrderByIdDesc(userId).filter { includeVolunteer || !it.type.isVolunteer }
        return subscriptions.map { factoryByType.getValue(it.type).toResponse(it) }
    }

    @Transactional
    fun deleteSubscription(subscriptionId: Long) {
        val userId = securityUtil.getCurrentUserId()
        val subscription = subscriptionRepository.findByIdAndUserId(subscriptionId, userId)
            ?: throw IllegalArgumentException("구독을 찾을 수 없거나 권한이 없습니다")
        subscriptionRepository.delete(subscription)
    }

    companion object {
        const val MAX_PER_USER = 200
    }
}
