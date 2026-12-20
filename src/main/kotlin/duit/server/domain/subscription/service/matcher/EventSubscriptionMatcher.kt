package duit.server.domain.subscription.service.matcher

import duit.server.domain.event.entity.Event
import duit.server.domain.eventtype.entity.LegacyEventType
import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.repository.SubscriptionRepository
import org.springframework.stereotype.Component

/**
 * 행사 등록/승인 시 매칭되는 구독을 찾는다.
 * EVENT_KEYWORD (제목·주최명, [KeywordMatcher] 규칙), EVENT_HOST (행사의 주최 중 하나라도 일치), EVENT_TYPE 3종 합집합.
 * EVENT_TYPE 은 그 유형의 구독, 그리고 관리자가 추가한 유형의 행사면 그 대체 유형을 옛 앱으로 구독한 것([Subscription.legacyMatch])이다.
 * 한 사용자가 여러 구독에 걸리면 모두 돌려준다. 사용자당 알람 한 건으로 줄이는 것은 SubscriptionNotificationService 몫이다.
 */
@Component
class EventSubscriptionMatcher(
    private val subscriptionRepository: SubscriptionRepository,
    private val eventTypeCatalog: EventTypeCatalog,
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

        return keywordMatches + hostMatches + typeMatches + legacyTypeMatches(event.eventType)
    }

    /** 옛 앱에는 새 유형의 행사가 대체 유형으로 보인다. 그 대체 유형을 옛 앱으로 구독한 사람에게도 알린다 */
    private fun legacyTypeMatches(eventType: String): List<Subscription> {
        if (LegacyEventType.contains(eventType)) return emptyList()
        val legacyCode = eventTypeCatalog.snapshotContaining(listOf(eventType)).legacyCodeOf(eventType)
        return subscriptionRepository.findAllByTypeAndEventTypeAndLegacyMatchTrue(SubscriptionType.EVENT_TYPE, legacyCode)
    }

    /** 키워드를 찾는 곳: 행사 제목과 주최명 */
    private fun searchableFields(event: Event): List<String> =
        (listOf(event.title) + event.hosts.map { it.name })
            .filter(String::isNotBlank)
            .map(KeywordMatcher::normalize)
}
