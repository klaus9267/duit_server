package duit.server.domain.subscription.service.matcher

import duit.server.domain.event.entity.Event
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import org.springframework.stereotype.Component

/**
 * 행사 등록/승인 시 매칭되는 구독을 찾는다.
 * EVENT_KEYWORD (제목·주최명, [KeywordMatcher] 규칙), EVENT_HOST (행사의 주최 중 하나라도 일치), EVENT_TYPE 3종 합집합.
 * 한 사용자가 여러 구독에 걸리면 모두 돌려준다. 사용자당 알람 한 건으로 줄이는 것은 SubscriptionNotificationService 몫이다.
 */
@Component
class EventSubscriptionMatcher(
    private val subscriptionRepository: SubscriptionRepository,
) {

    fun findMatchedSubscriptions(event: Event): List<Subscription> {
        val fields = searchableFields(event)
        val keywordMatches = subscriptionRepository
            .findAllByType(SubscriptionType.EVENT_KEYWORD)
            .filter { KeywordMatcher.matches(KeywordMatcher.tokens(it.keyword!!), fields) }

        val hostMatches = event.hosts.mapNotNull { it.id }
            .takeIf { it.isNotEmpty() }
            ?.let { hostIds -> subscriptionRepository.findAllByTypeAndHostIdIn(SubscriptionType.EVENT_HOST, hostIds) }
            .orEmpty()

        val typeMatches = subscriptionRepository
            .findAllByTypeAndEventType(SubscriptionType.EVENT_TYPE, event.eventType)

        return keywordMatches + hostMatches + typeMatches
    }

    /** 키워드를 찾는 곳: 행사 제목과 주최명 */
    private fun searchableFields(event: Event): List<String> =
        (listOf(event.title) + event.hosts.map { it.name })
            .filter(String::isNotBlank)
            .map(KeywordMatcher::normalize)
}
