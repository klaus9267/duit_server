package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.service.AlarmDelivery
import duit.server.domain.common.extensions.ellipsize
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.entity.DeadlineAlarmRun
import duit.server.domain.deadline.repository.DeadlineAlarmRunRepository
import duit.server.domain.event.entity.Event
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.user.entity.User
import duit.server.domain.volunteer.entity.VolunteerProgram
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 마감 알림을 알림함에 올리고 푸시한다. 부르는 쪽([DeadlineAlarmService])이 사용자를 나눠 트랜잭션을 짧게 한다.
 * 같은 공고의 같은 알람이 있으면 그 행을 다시 올린다 (3일 전에 만든 알람이 하루 전에 알림함 맨 위로 온다).
 * 북마크한 공고는 사용자당 한 건으로 묶는다. 지원한 곳은 폰이 곳마다 수험번호를 붙여 보여 주도록 묶지 않는다.
 */
@Service
class DeadlineAlarmWriter(
    private val alarmRepository: AlarmRepository,
    private val alarmDelivery: AlarmDelivery,
    private val runRepository: DeadlineAlarmRunRepository,
    private val entityManager: EntityManager,
) {

    @Transactional
    fun raise(drafts: List<DeadlineAlarmDraft>, now: LocalDateTime) {
        val previous = drafts.mapNotNull(DeadlineAlarmDraft::previousAlarmId).chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap(alarmRepository::findAllById)
            .associateBy { it.id!! }
        val draftsByAlarm = drafts.associateBy { draft ->
            val title = DeadlineAlarmTexts.title(draft.alarm, draft.label, now).ellipsize(Alarm.TITLE_LENGTH)
            val body = DeadlineAlarmTexts.body(draft.alarm, draft.label).ellipsize(Alarm.BODY_LENGTH)
            previous[draft.previousAlarmId]?.apply { raiseAgain(now, title, body) } ?: newAlarm(draft.alarm, title, body)
        }

        // 받는 사람은 고를 때 이미 푸시를 켠 사용자로 걸렀다.
        // 밤에 보내지 않는 것은 부르는 쪽이 지킨다. 여기서 아침으로 미루면 "오늘 마감" 이 틀린 말이 된다
        alarmDelivery.deliver(draftsByAlarm.keys.toList(), urgent = true, allowsPush = { true }) { userId, alarms ->
            val (applied, bookmarked) = alarms.map { it to draftsByAlarm.getValue(it) }.partition { (_, draft) -> draft.alarm is SelectionAlarm }
            applied.map { (alarm, draft) -> single(alarm, draft).copy(completedByApp = true) } + listOfNotNull(bookmarkPush(userId, bookmarked))
        }
    }

    /** 회차를 끝낸 것으로 적는다. 오래된 기록은 지운다 */
    @Transactional
    fun finish(slotAt: LocalDateTime, alarmCount: Int, now: LocalDateTime) {
        runRepository.save(DeadlineAlarmRun(slotAt = slotAt, finishedAt = now, alarmCount = alarmCount))
        runRepository.deleteOlderThan(now.minusDays(RUN_RETENTION_DAYS))
    }

    /** ID 로만 가리켜, 알람마다 회원과 공고를 조회하지 않는다 */
    private fun newAlarm(planned: PlannedAlarm, title: String, body: String) = Alarm(
        user = entityManager.getReference(User::class.java, planned.userId),
        event = referenceIf(AlarmTargetType.EVENT, planned.target, Event::class.java),
        jobPosting = referenceIf(AlarmTargetType.JOB_POSTING, planned.target, JobPosting::class.java),
        volunteerProgram = referenceIf(AlarmTargetType.VOLUNTEER_PROGRAM, planned.target, VolunteerProgram::class.java),
        type = planned.type,
        title = title,
        body = body,
        link = if (planned is SelectionAlarm) JobApplication.linkOf(planned.target.id) else null,
    )

    private fun <T> referenceIf(type: AlarmTargetType, target: DeadlineTarget, entity: Class<T>): T? =
        if (target.type == type) entityManager.getReference(entity, target.id) else null

    private fun single(alarm: Alarm, draft: DeadlineAlarmDraft) =
        SubscriptionPush(draft.alarm.userId, alarm.title!!, alarm.body!!, targetData(alarm, draft))

    /** 한 건이면 그 공고를, 여러 건이면 가장 급한 것을 대표로 묶는다 */
    private fun bookmarkPush(userId: Long, alarms: List<Pair<Alarm, DeadlineAlarmDraft>>): SubscriptionPush? {
        if (alarms.size < 2) return alarms.firstOrNull()?.let { (alarm, draft) -> single(alarm, draft) }
        val planned = alarms.map { (_, draft) -> draft.alarm as BookmarkAlarm to draft.label }
        val (first, label) = planned.minWith(compareBy(DeadlineAlarmTexts.BY_URGENCY) { it.first })
        return SubscriptionPush(
            userId = userId,
            title = DeadlineAlarmTexts.digestTitle(planned.map { it.first }),
            body = DeadlineAlarmTexts.digestBody(first, label, others = alarms.size - 1),
            data = SubscriptionPushComposer.digestData(alarms.size, planned.mapTo(mutableSetOf()) { it.first.target.type }.singleOrNull()),
        )
    }

    private fun targetData(alarm: Alarm, draft: DeadlineAlarmDraft): Map<String, String> {
        val target = draft.alarm.target
        return SubscriptionPushComposer.targetData(
            type = alarm.type,
            alarmId = alarm.id!!,
            eventId = if (target.type == AlarmTargetType.EVENT) target.id else draft.label.eventId,
            jobPostingId = target.id.takeIf { target.type == AlarmTargetType.JOB_POSTING },
            volunteerProgramId = target.id.takeIf { target.type == AlarmTargetType.VOLUNTEER_PROGRAM },
            link = alarm.link,
        )
    }

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private const val RUN_RETENTION_DAYS = 30L
    }
}
