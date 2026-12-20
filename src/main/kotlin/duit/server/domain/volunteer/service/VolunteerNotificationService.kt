package duit.server.domain.volunteer.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.entity.EVENT_SUBSCRIPTION_ALARM_TYPES
import duit.server.domain.alarm.entity.VOLUNTEER_SUBSCRIPTION_ALARM_TYPES
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.subscription.entity.VOLUNTEER_SUBSCRIPTION_TYPES
import duit.server.domain.subscription.entity.toAlarmType
import duit.server.domain.subscription.repository.SubscriptionRepository
import duit.server.domain.subscription.service.SubscriptionLabels
import duit.server.domain.subscription.service.matcher.KeywordMatcher
import duit.server.domain.subscription.service.push.PushQuietHours
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerCategory
import duit.server.domain.volunteer.entity.VolunteerProgram
import duit.server.domain.volunteer.repository.VolunteerBookmarkRepository
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.repository.VolunteerProgramRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 봉사 알림.
 *
 * 새로 열린 카드 ([notifyOpenedPrograms], 수집 뒤 10분마다):
 *  - 피드에 보이는 카드 중 아직 알리지 않았거나 다시 열린 카드. 첫 상세를 읽는 중인 카드는 분류가 정해질 때까지 기다린다
 *    (상세를 읽으면 분류·자격이 바뀐다). 오래 기다리면([SETTLE_LIMIT]) 그대로 알린다.
 *  - 올라온 지(다시 열린 지) [FRESH_WINDOW] 가 지난 카드는 알리지 않는다 (처음 수집, 상세 밀림).
 *  - 구독: 기관 > 키워드 > 지역 순으로 한 사람에게 한 건. 고른 자격으로 지원할 수 없는 카드는 뺀다.
 *    키워드는 기타 분류를, 지역은 간호·의료 현장 분류가 아닌 카드를 알리지 않는다 (지역 하나에 공고가 너무 많다).
 *    DU-IT 행사로 이미 행사 구독 알림을 받은 사람에게는 다시 알리지 않는다.
 *  - 다시 열린 카드: 구독 알림을 다시 올리고, 북마크한 사람에게 알린다. 한 카드는 [REOPEN_COOLDOWN] 에 한 번만.
 *
 * 북마크 마감 알림 ([remindClosingBookmarks], 매일 아침): 내일 모집이 끝나는 북마크 카드.
 *
 * 푸시는 사용자당 한 건 (여러 건이면 묶음). 조용한 시간에는 알림함에만 두고 아침에 보낸다 (SubscriptionDigestService).
 * 북마크 알림은 행사 북마크 알림처럼 푸시와 북마크 알림을 켠 사용자에게만 만든다.
 */
@Service
class VolunteerNotificationService(
    private val programRepository: VolunteerProgramRepository,
    private val postingRepository: VolunteerPostingRepository,
    private val bookmarkRepository: VolunteerBookmarkRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val alarmRepository: AlarmRepository,
    private val pushSender: SubscriptionPushSender,
    private val quietHours: PushQuietHours,
    private val subscriptionLabels: SubscriptionLabels,
) {
    /** 처음 알림을 켤 때: 이미 있는 카드는 새 카드가 아니므로 알린 것으로만 둔다 */
    @Transactional
    fun baseline(now: LocalDateTime): Int = programRepository.markAllAlerted(now)

    @Transactional
    fun notifyOpenedPrograms(now: LocalDateTime): NotifyResult {
        val awaiting = programRepository.findAwaitingAlert()
        if (awaiting.isEmpty()) return NotifyResult()
        val unsettled = awaiting.mapNotNull { it.id }.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(postingRepository::findProgramIdsAwaitingDetail).toSet()
        val ready = awaiting.filter { it.id !in unsettled || discoveredAt(it) < now.minus(SETTLE_LIMIT) }
        val (reopened, opened) = ready.partition { it.alertedAt != null }
        val (alertable, quiet) = (opened.filter { openedAt(it) >= now.minus(FRESH_WINDOW) } +
            reopened.filter { it.alertedAt!! < now.minus(REOPEN_COOLDOWN) && openedAt(it) >= now.minus(FRESH_WINDOW) })
            .let { alertable -> alertable to ready.filterNot(alertable::contains) }

        val subscriptionAlarms = subscriptionAlarms(alertable, reopenedIds = reopened.mapTo(mutableSetOf()) { it.id!! }, now)
        val bookmarkAlarms = bookmarkAlarms(alertable.filter { it in reopened }, AlarmType.VOLUNTEER_RECRUITMENT_START, now)
        ready.forEach { it.markAlerted(now) }
        push(subscriptionAlarms + bookmarkAlarms)
        return NotifyResult(
            alerted = alertable.size,
            skipped = quiet.size,
            waiting = awaiting.size - ready.size,
            alarms = subscriptionAlarms.size + bookmarkAlarms.size,
        )
    }

    /** 내일 모집이 끝나는 카드를 북마크한 사람에게 알린다. 하루에 한 번 */
    @Transactional
    fun remindClosingBookmarks(today: LocalDate, now: LocalDateTime): Int {
        val programIds = programRepository.findOpenIdsClosingOn(today.plusDays(1))
        if (programIds.isEmpty()) return 0
        val programs = programIds.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap(programRepository::findAllWithOrganizationByIdIn)
            .filter { it.listed }
        val alarms = bookmarkAlarms(programs, AlarmType.VOLUNTEER_RECRUITMENT_END, now) { it.createdAt.toLocalDate() < today }
        push(alarms)
        return alarms.size
    }

    /** 사용자마다 사유가 가장 구체적인 구독 하나로 알람 한 건. 다시 열린 카드는 있던 알람을 다시 올린다 */
    private fun subscriptionAlarms(programs: List<VolunteerProgram>, reopenedIds: Set<Long>, now: LocalDateTime): List<Alarm> {
        if (programs.isEmpty()) return emptyList()
        val subscriptions = subscriptionRepository.findAllByTypeIn(VOLUNTEER_SUBSCRIPTION_TYPES)
        if (subscriptions.isEmpty()) return emptyList()
        val programIds = programs.map { it.id!! }
        val existing = programIds.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { alarmRepository.findAllByVolunteerProgramIdInAndTypeIn(it, VOLUNTEER_SUBSCRIPTION_ALARM_TYPES) }
            .groupBy { it.user.id!! to it.volunteerProgram!!.id!! }
        val eventNotified = programs.mapNotNull { it.event?.id }.takeIf { it.isNotEmpty() }
            ?.chunked(IN_CLAUSE_CHUNK_SIZE)
            ?.flatMap { alarmRepository.findEventAlarmUsers(it, EVENT_SUBSCRIPTION_ALARM_TYPES) }
            ?.mapTo(mutableSetOf()) { it.eventId to it.userId }
            .orEmpty()

        return programs.flatMap { program ->
            val reopened = program.id in reopenedIds
            subscriptions.filter { matches(it, program) }
                .groupBy { it.user.id!! }
                .filterKeys { userId -> reopened || program.event?.id?.let { (it to userId) in eventNotified } != true }
                .map { (userId, matched) ->
                    val subscription = matched.minWith(REASON_ORDER)
                    val previous = existing[userId to program.id!!]
                    when {
                        previous == null -> Alarm(
                            user = subscription.user,
                            volunteerProgram = program,
                            type = subscription.type.toAlarmType(),
                            subscriptionLabel = subscriptionLabels.of(subscription),
                        )
                        reopened -> previous.maxBy { it.createdAt }.apply { raiseAgain(now) }
                        else -> null
                    }
                }
                .filterNotNull()
        }
    }

    /** 카드를 북마크한 사람 중 푸시·북마크 알림을 켠 사람에게. 같은 알람이 있으면 [raise] 일 때만 다시 올린다 */
    private fun bookmarkAlarms(
        programs: List<VolunteerProgram>,
        type: AlarmType,
        now: LocalDateTime,
        raise: (Alarm) -> Boolean = { true },
    ): List<Alarm> {
        if (programs.isEmpty()) return emptyList()
        val programsById = programs.associateBy { it.id!! }
        val existing = programsById.keys.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { alarmRepository.findAllByVolunteerProgramIdInAndTypeIn(it, listOf(type)) }
            .associateBy { it.user.id!! to it.volunteerProgram!!.id!! }
        return programsById.keys.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(bookmarkRepository::findAllByProgramIdIn)
            .filter { wantsBookmarkAlarms(it.user) }
            .mapNotNull { bookmark ->
                val program = programsById.getValue(bookmark.program.id!!)
                val previous = existing[bookmark.user.id!! to program.id!!]
                when {
                    previous == null -> Alarm(user = bookmark.user, volunteerProgram = program, type = type)
                    raise(previous) -> previous.apply { raiseAgain(now) }
                    else -> null
                }
            }
    }

    /** 알람을 저장하고 사용자당 푸시 한 건. 조용한 시간이면 아침으로 미룬다 */
    private fun push(alarms: List<Alarm>) {
        if (alarms.isEmpty()) return
        val quiet = quietHours.isQuietNow()
        val pushable = alarms.filter { it.user.allowsPush() }
        if (quiet) pushable.forEach { it.pushPending = true }
        alarmRepository.saveAll(alarms)
        if (quiet) return
        pushSender.sendAfterCommit(
            pushable.groupBy { it.user.id!! }.map { (userId, userAlarms) -> pushOf(userId, userAlarms) }
        )
    }

    private fun pushOf(userId: Long, alarms: List<Alarm>): SubscriptionPush =
        if (alarms.size == 1) SubscriptionPushComposer.single(alarms.single())
        else SubscriptionPushComposer.digest(userId, alarms.sortedWith(compareBy { PUSH_PRIORITY.indexOf(it.type) }), overnight = false)

    private fun matches(subscription: Subscription, program: VolunteerProgram): Boolean {
        val eligibility = subscription.eligibility ?: return false
        if (!program.traits.allows(eligibility)) return false
        return when (subscription.type) {
            SubscriptionType.VOLUNTEER_ORGANIZATION -> subscription.volunteerOrganization?.id == program.organization.id
            SubscriptionType.VOLUNTEER_KEYWORD -> program.category != VolunteerCategory.OTHER &&
                subscription.keyword?.let { KeywordMatcher.matches(it, listOf(program.title, program.organization.name, program.place)) } == true
            SubscriptionType.VOLUNTEER_REGION -> program.category in VolunteerCategory.REGION_ALERT &&
                program.region == subscription.region && (subscription.sigungu == null || subscription.sigungu == program.sigungu)
            else -> false
        }
    }

    private fun wantsBookmarkAlarms(user: User): Boolean = user.allowsPush() && user.alarmSettings?.bookmark == true

    /** 서버가 카드를 처음 본 때(다시 열렸으면 그때). 상세를 기다리는 시간은 여기서 잰다 */
    private fun discoveredAt(program: VolunteerProgram): LocalDateTime = program.reopenedAt ?: program.createdAt

    /** 카드가 열린 때: 다시 열렸으면 그때, 아니면 가장 최근 회차가 올라온 때 */
    private fun openedAt(program: VolunteerProgram): LocalDateTime =
        listOfNotNull(program.reopenedAt, program.lastPostedAt).max()

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private val FRESH_WINDOW: Duration = Duration.ofDays(3)
        private val SETTLE_LIMIT: Duration = Duration.ofHours(12)
        private val REOPEN_COOLDOWN: Duration = Duration.ofDays(7)

        private val REASON_PRIORITY = listOf(
            SubscriptionType.VOLUNTEER_ORGANIZATION,
            SubscriptionType.VOLUNTEER_KEYWORD,
            SubscriptionType.VOLUNTEER_REGION,
        )
        private val REASON_ORDER: Comparator<Subscription> =
            compareBy<Subscription> { REASON_PRIORITY.indexOf(it.type) }.thenBy { it.id }

        /** 묶음 푸시의 대표: 북마크 알림, 기관, 키워드, 지역 순 */
        private val PUSH_PRIORITY = listOf(
            AlarmType.VOLUNTEER_RECRUITMENT_END,
            AlarmType.VOLUNTEER_RECRUITMENT_START,
            AlarmType.VOLUNTEER_SUBSCRIPTION_ORGANIZATION,
            AlarmType.VOLUNTEER_SUBSCRIPTION_KEYWORD,
            AlarmType.VOLUNTEER_SUBSCRIPTION_REGION,
        )
    }
}

data class NotifyResult(val alerted: Int = 0, val skipped: Int = 0, val waiting: Int = 0, val alarms: Int = 0)
