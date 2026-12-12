package duit.server.domain.subscription.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.EVENT_SUBSCRIPTION_ALARM_TYPES
import duit.server.domain.alarm.entity.JOB_SUBSCRIPTION_ALARM_TYPES
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.repository.UserJobPostingKey
import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.entity.toAlarmType
import duit.server.domain.subscription.service.matcher.EventSubscriptionMatcher
import duit.server.domain.subscription.service.matcher.JobSubscriptionMatcher
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 구독 매칭 → 알람 생성 → 푸시.
 *
 * - 사용자 한 명은 같은 행사·공고에 대해 알람을 한 건만 받는다. 여러 구독에 걸리면 더 구체적인 사유 하나를 고른다
 *   (주최 > 키워드 > 유형, 회사 > 키워드).
 * - 푸시는 사용자당 한 번: 한 번의 수집에서 공고 여러 건이 걸리면 "새 맞춤 채용공고 N건" 하나로 묶는다.
 * - 푸시 알림을 켜지 않은 사용자([duit.server.domain.user.entity.User.allowsPush])에게는 알림함에만 남기고 푸시하지 않는다.
 * - 조용한 시간([PushQuietHours])에는 알림함에만 남기고 푸시를 미뤄 둔다 ([Alarm.pushPending]).
 *   아침에 사용자당 한 건으로 묶어서 보낸다 ([SubscriptionDigestService]).
 *
 * 알람 행은 호출한 트랜잭션(승인, 수집)과 함께 커밋하고, 푸시는 커밋 뒤 푸시 전용 스레드에서 보낸다 ([SubscriptionPushSender]).
 *
 * 호출 지점:
 *  - [duit.server.domain.event.service.EventService] 행사 승인 시 (PENDING → RECRUITMENT_WAITING, autoApprove 포함)
 *  - [duit.server.domain.job.service.JobSyncWriter] 채용공고 수집 후 새 공고를 모아서
 */
@Service
class SubscriptionNotificationService(
    private val eventMatcher: EventSubscriptionMatcher,
    private val jobMatcher: JobSubscriptionMatcher,
    private val alarmRepository: AlarmRepository,
    private val pushSender: SubscriptionPushSender,
    private val quietHours: PushQuietHours,
) {

    @Transactional
    fun notifyOnEventApproved(event: Event) {
        val notified = alarmRepository.findUserIdsByEventIdAndTypeIn(event.id!!, EVENT_SUBSCRIPTION_ALARM_TYPES).toSet()
        val created = eventMatcher.findMatchedSubscriptions(event)
            .groupBy { it.user.id!! }
            .filterKeys { it !in notified }
            .values
            .map { subscriptions -> subscriptions.minWith(EVENT_REASON_ORDER) }
            .map { subscription -> NewAlarm(subscription, Alarm(user = subscription.user, event = event, type = subscription.type.toAlarmType(), subscriptionLabel = labelOf(subscription))) }
        if (created.isEmpty()) return

        val pushNow = saveAndPickPushNow(created)
        pushSender.sendAfterCommit(pushNow.map { SubscriptionPushComposer.single(it.alarm, it.subscription.id) })
    }

    /** 한 번의 수집에서 새로 들어온 공고들. company, keywordList 를 읽어 둔 상태로 넘긴다 */
    @Transactional
    fun notifyOnJobPostingsCreated(jobPostings: List<JobPosting>) {
        val matches = jobMatcher.findMatches(jobPostings)
        if (matches.isEmpty()) return

        val notified = matches.map { it.jobPosting.id!! }.distinct()
            .chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { alarmRepository.findUserJobPostingKeys(it, JOB_SUBSCRIPTION_ALARM_TYPES) }
            .toSet()
        val created = matches
            .groupBy { UserJobPostingKey(it.subscription.user.id!!, it.jobPosting.id!!) }
            .filterKeys { it !in notified }
            .values
            .map { sameTarget -> sameTarget.minWith(compareBy(JOB_REASON_ORDER) { it.subscription }) }
            .map { match ->
                val subscription = match.subscription
                NewAlarm(subscription, Alarm(user = subscription.user, jobPosting = match.jobPosting, type = subscription.type.toAlarmType(), subscriptionLabel = labelOf(subscription)))
            }
        if (created.isEmpty()) return

        val pushNow = saveAndPickPushNow(created)
        pushSender.sendAfterCommit(
            pushNow.groupBy { it.alarm.user.id!! }
                .map { (userId, alarms) -> jobPush(userId, alarms) }
        )
    }

    /**
     * 알람을 저장하고, 지금 푸시할 알람을 돌려준다.
     * 푸시를 켠 사용자라도 조용한 시간이면 [Alarm.pushPending] 으로 미뤄 두고, 아침에 보낸다.
     */
    private fun saveAndPickPushNow(created: List<NewAlarm>): List<NewAlarm> {
        val quiet = quietHours.isQuietNow()
        val pushable = created.filter { it.alarm.user.allowsPush() }
        if (quiet) pushable.forEach { it.alarm.pushPending = true }
        alarmRepository.saveAll(created.map(NewAlarm::alarm))
        return if (quiet) emptyList() else pushable
    }

    /**
     * 한 건이면 그 공고를, 여러 건이면 묶어서.
     * 묶음은 회사 구독으로 걸린 공고가 있으면 그중 최신 공고를, 없으면 키워드로 걸린 최신 공고를 대표로 보여 준다
     */
    private fun jobPush(userId: Long, alarms: List<NewAlarm>): SubscriptionPush {
        if (alarms.size == 1) return SubscriptionPushComposer.single(alarms[0].alarm, alarms[0].subscription.id)
        val ordered = alarms.sortedWith(
            compareBy<NewAlarm> { JOB_REASON_PRIORITY.indexOf(it.subscription.type) }
                .thenByDescending { it.alarm.jobPosting!!.id }
        )
        return SubscriptionPushComposer.digest(userId, ordered.map(NewAlarm::alarm), overnight = false)
    }

    private fun labelOf(subscription: Subscription): String? = when (subscription.type) {
        SubscriptionType.EVENT_KEYWORD, SubscriptionType.JOB_KEYWORD -> subscription.keyword
        SubscriptionType.EVENT_HOST -> subscription.host?.name
        SubscriptionType.EVENT_TYPE -> subscription.eventType?.displayName
        SubscriptionType.JOB_COMPANY -> subscription.company?.corpNm
    }?.trim()?.take(Alarm.SUBSCRIPTION_LABEL_LENGTH)?.takeIf(String::isNotEmpty)

    private class NewAlarm(val subscription: Subscription, val alarm: Alarm)

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000

        /** 같은 대상에 여러 구독이 걸리면 앞의 사유를 쓴다 (더 구체적인 쪽) */
        private val EVENT_REASON_PRIORITY = listOf(SubscriptionType.EVENT_HOST, SubscriptionType.EVENT_KEYWORD, SubscriptionType.EVENT_TYPE)
        private val JOB_REASON_PRIORITY = listOf(SubscriptionType.JOB_COMPANY, SubscriptionType.JOB_KEYWORD)

        private val EVENT_REASON_ORDER: Comparator<Subscription> =
            compareBy<Subscription> { EVENT_REASON_PRIORITY.indexOf(it.type) }.thenBy { it.id }
        private val JOB_REASON_ORDER: Comparator<Subscription> =
            compareBy<Subscription> { JOB_REASON_PRIORITY.indexOf(it.type) }.thenBy { it.id }
    }
}
