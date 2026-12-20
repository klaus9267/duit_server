package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.eventtype.service.EventTypeCatalog
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import org.springframework.stereotype.Component

/** 알람에 남기는 구독 대상 이름 ([Alarm.subscriptionLabel]): 키워드, 주최명, 회사명, 행사 유형명, 봉사 기관명, 지역 */
@Component
class SubscriptionLabels(
    private val eventTypeCatalog: EventTypeCatalog,
) {
    fun of(subscription: Subscription): String? = when (subscription.type) {
        SubscriptionType.EVENT_KEYWORD, SubscriptionType.JOB_KEYWORD, SubscriptionType.VOLUNTEER_KEYWORD -> subscription.keyword
        SubscriptionType.EVENT_HOST -> subscription.host?.name
        SubscriptionType.EVENT_TYPE -> subscription.eventType?.let { eventTypeCatalog.snapshotContaining(listOf(it)).nameOf(it) }
        SubscriptionType.JOB_COMPANY -> subscription.company?.corpNm
        SubscriptionType.VOLUNTEER_ORGANIZATION -> subscription.volunteerOrganization?.name
        SubscriptionType.VOLUNTEER_REGION -> listOfNotNull(subscription.region?.displayName, subscription.sigungu).joinToString(" ")
    }?.trim()?.take(Alarm.SUBSCRIPTION_LABEL_LENGTH)?.takeIf(String::isNotEmpty)
}
