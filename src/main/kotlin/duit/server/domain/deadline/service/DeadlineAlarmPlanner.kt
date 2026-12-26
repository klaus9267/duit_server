package duit.server.domain.deadline.service

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.repository.RaisedAlarm
import duit.server.domain.deadline.dto.DeadlineTarget
import duit.server.domain.deadline.dto.DeadlineTargetLabel
import duit.server.domain.deadline.repository.DeadlineAlarmQueryRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.LocalDateTime

/** 만들거나 다시 올릴 알림 하나 */
data class DeadlineAlarmDraft(
    val alarm: PlannedAlarm,
    val label: DeadlineTargetLabel,
    /** 같은 공고의 같은 알람을 전에 올렸으면 그 알람. 새로 만들지 않고 다시 올린다 */
    val previousAlarmId: Long?,
)

/** 한 회차에 할 일 */
data class DeadlineAlarmSlotPlan(
    val drafts: List<DeadlineAlarmDraft>,
    /** 앞선 실행에서 이미 올린 것까지 더한 이 회차의 알림 수 */
    val total: Int,
)

/**
 * 마감 알림으로 보낼 것을 고른다. 회차 발송과 "다음에 올 알림" 이 같은 조건([DeadlineAlarmQueryRepository])과 규칙([DeadlineAlarmRules])을 쓴다.
 *
 * 오늘 이미 올린 알람은 뺀다. 도중에 멈춘 회차를 다시 해도, 낮에 받는 시각을 바꿔도 같은 알림이 두 번 가지 않는다.
 */
@Service
@Transactional(readOnly = true)
class DeadlineAlarmPlanner(
    private val queryRepository: DeadlineAlarmQueryRepository,
    private val alarmRepository: AlarmRepository,
) {

    /** [slotAt] 회차에 보낼 알림. 그 사이 마감한 북마크는 뺀다 (늦게 도는 회차) */
    fun planSlot(slotAt: LocalDateTime, now: LocalDateTime): DeadlineAlarmSlotPlan {
        val today = slotAt.toLocalDate()
        val bookmarks = DeadlineAlarmRules.plan(
            closing = queryRepository.findClosing(today, slotAt.hour),
            opening = if (slotAt.hour == DeadlineAlarmRules.MORNING_HOUR) queryRepository.findOpening(today) else emptyList(),
        ).filterNot { it.bookmark.isClosed(now) }
        val planned = (bookmarks + DeadlineAlarmRules.plan(queryRepository.findApplied(today))).filter { it.at == slotAt }

        val previous = previousAlarms(planned)
        val remaining = planned.filterNot { previous[it.key()].isRaisedOn(today) }
        val labels = queryRepository.findLabels(remaining.map(PlannedAlarm::target))
        return DeadlineAlarmSlotPlan(
            drafts = remaining.mapNotNull { alarm ->
                labels[alarm.target]?.let { DeadlineAlarmDraft(alarm, it, previous[alarm.key()]?.alarmId) }
            },
            total = planned.size,
        )
    }

    /** [userId] 에게 앞으로 올 알림을 가까운 것부터 [size] 개 */
    fun findUpcoming(userId: Long, now: LocalDateTime, size: Int): List<Pair<PlannedAlarm, DeadlineTargetLabel>> {
        val today = now.toLocalDate()
        val bookmarks = DeadlineAlarmRules.plan(
            closing = queryRepository.findClosingOf(userId, today),
            opening = queryRepository.findOpeningOf(userId, today),
        )
        val planned = (bookmarks + DeadlineAlarmRules.plan(queryRepository.findAppliedOf(userId, today))).filter { it.at > now }

        val previous = previousAlarms(planned.filter { it.at.toLocalDate() == today })
        val upcoming = planned
            .filterNot { it.at.toLocalDate() == today && previous[it.key()].isRaisedOn(today) }
            .sortedWith(compareBy(PlannedAlarm::at).then(DeadlineAlarmTexts.BY_URGENCY))
            .take(size)
        val labels = queryRepository.findLabels(upcoming.map(PlannedAlarm::target))
        return upcoming.mapNotNull { alarm -> labels[alarm.target]?.let { alarm to it } }
    }

    private fun previousAlarms(planned: List<PlannedAlarm>): Map<AlarmKey, RaisedAlarm> =
        planned.groupBy { it.target.type }.flatMap { (targetType, alarms) ->
            val types = alarms.map(PlannedAlarm::type).distinct()
            alarms.map { it.target.id }.distinct().chunked(IN_CLAUSE_CHUNK_SIZE)
                .flatMap { ids ->
                    when (targetType) {
                        AlarmTargetType.EVENT -> alarmRepository.findRaisedByEventIdIn(ids, types)
                        AlarmTargetType.JOB_POSTING -> alarmRepository.findRaisedByJobPostingIdIn(ids, types)
                        AlarmTargetType.VOLUNTEER_PROGRAM -> alarmRepository.findRaisedByVolunteerProgramIdIn(ids, types)
                    }
                }
                .map { AlarmKey(it.userId, it.type, DeadlineTarget(targetType, it.targetId)) to it }
        }
            // 채용 알람은 DB 가 겹침을 막지 않으므로, 여럿이면 가장 나중에 올린 것을 본다
            .sortedWith(compareBy(nullsFirst()) { (_, raised) -> raised.createdAt })
            .toMap()

    private fun PlannedAlarm.key() = AlarmKey(userId, type, target)

    private fun RaisedAlarm?.isRaisedOn(date: LocalDate): Boolean = this?.createdAt?.let { it >= date.atStartOfDay() } == true

    private data class AlarmKey(val userId: Long, val type: AlarmType, val target: DeadlineTarget)

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
    }
}
