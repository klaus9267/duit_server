package duit.server.domain.deadline.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.service.AlarmDelivery
import duit.server.domain.common.extensions.ellipsize
import duit.server.domain.deadline.dto.isDeadlinePassed
import duit.server.domain.deadline.repository.DeadlineAlarmQueryRepository
import duit.server.domain.deadline.repository.JobChangeReceiver
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.job.dto.JobDeadline
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.domain.user.repository.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 북마크한 공고의 마감이나 지원 자격이 바뀌면 바로 알린다. 무엇이 바뀌었는지는 알람의 제목과 내용에 남긴다.
 *
 * - 받는 사람: 북마크 알림을 받는 사용자 중 "공고가 바뀔 때" 를 켠 사람 ([DeadlineAlarmQueryRepository]).
 * - 봉사 카드는 회차를 모은 것이라 마감일이 자주 움직인다. 알리지 않는다.
 * - 같은 공고가 또 바뀌면 있던 알람을 새 내용으로 다시 올린다.
 * - 조용한 시간에 바뀌었으면 아침에 알린다 ([AlarmDelivery]).
 */
@Service
class PostingChangeNotificationService(
    private val queryRepository: DeadlineAlarmQueryRepository,
    private val jobPostingRepository: JobPostingRepository,
    private val alarmRepository: AlarmRepository,
    private val userRepository: UserRepository,
    private val alarmDelivery: AlarmDelivery,
) {

    /** 한 번의 동기화에서 바뀐 공고들. 겹친 공고를 여러 출처에서 북마크했으면 우선 출처의 변경만 알린다 */
    @Transactional
    fun notifyJobPostingsChanged(changes: List<JobPostingChange>) {
        val changesById = changes.associateBy(JobPostingChange::jobPostingId)
        val receivers = queryRepository.findJobChangeReceivers(changesById.keys)
        if (receivers.isEmpty()) return

        val changedIds = receivers.map(JobChangeReceiver::jobPostingId).distinct()
        val postings = changedIds.chunked(IN_CLAUSE_CHUNK_SIZE).flatMap(jobPostingRepository::findAllWithCompanyByIdIn)
            .associateBy { it.id!! }
        val previous = changedIds.chunked(IN_CLAUSE_CHUNK_SIZE)
            .flatMap { alarmRepository.findAllByJobPostingIdInAndType(it, AlarmType.JOB_CHANGED) }
            .associateBy { it.user.id!! to it.jobPosting!!.id!! }

        val now = LocalDateTime.now()
        val alarms = receivers.mapNotNull { receiver -> postings[receiver.jobPostingId]?.let { receiver.userId to it } }
            .groupBy { (userId, posting) -> userId to (posting.duplicateOfId ?: posting.id!!) }
            .values
            .map { copies -> copies.minWith(compareBy({ (_, posting) -> posting.sourceType }, { (_, posting) -> posting.id })) }
            .map { (userId, posting) ->
                val (title, body) = textOf(changesById.getValue(posting.id!!), posting)
                previous[userId to posting.id]?.apply { raiseAgain(now, title, body) }
                    ?: Alarm(user = userRepository.getReferenceById(userId), jobPosting = posting, type = AlarmType.JOB_CHANGED, title = title, body = body)
            }
        alarmDelivery.deliver(alarms, allowsPush = { true })
    }

    /**
     * 행사를 고친 트랜잭션에서 부른다. 승인된 행사의 모집 마감 날짜가 다른 날로 바뀌었을 때만 알린다.
     * 시각만 바뀐 것, 마감일이 새로 생기거나 없어진 것, 이미 지난 날로 바뀐 것은 알리지 않는다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun notifyEventDeadlineChanged(event: Event, previousEndAt: LocalDateTime?) {
        val now = LocalDateTime.now()
        val endAt = event.recruitmentEndAt ?: return
        if (previousEndAt == null || previousEndAt.toLocalDate() == endAt.toLocalDate()) return
        if (event.status == EventStatus.PENDING || endAt.isDeadlinePassed(now)) return

        val eventId = event.id!!
        val receiverIds = queryRepository.findEventChangeReceiverIds(eventId)
        if (receiverIds.isEmpty()) return
        val previous = alarmRepository.findAllByEventIdAndType(eventId, AlarmType.EVENT_CHANGED).associateBy { it.user.id!! }
        val title = "모집 마감일이 바뀌었어요"
        val body = "${DeadlineAlarmTexts.dateText(previousEndAt.toLocalDate())} → ${DeadlineAlarmTexts.dateText(endAt.toLocalDate())}"
        val alarms = receiverIds.map { userId ->
            previous[userId]?.apply { raiseAgain(now, title, body) }
                ?: Alarm(user = userRepository.getReferenceById(userId), event = event, type = AlarmType.EVENT_CHANGED, title = title, body = body)
        }
        alarmDelivery.deliver(alarms, allowsPush = { true })
    }

    /** 자격만 바뀌었으면 어느 공고인지 알 수 있게 공고 제목을 적는다 */
    private fun textOf(change: JobPostingChange, posting: JobPosting): Pair<String, String> {
        val deadline = change.deadline?.let { "${textOf(it.before)} → ${textOf(it.after)}" }
        return when {
            deadline == null -> "지원 자격이 바뀌었어요" to (posting.wantedTitle?.takeIf(String::isNotBlank) ?: "채용공고").ellipsize(TITLE_IN_BODY_LENGTH)
            change.requirementsChanged -> "공고 내용이 바뀌었어요" to "마감일 $deadline · 지원 자격"
            else -> "채용 마감일이 바뀌었어요" to deadline
        }
    }

    private fun textOf(deadline: JobDeadline): String = deadline.date?.let(DeadlineAlarmTexts::dateText) ?: CloseType.ON_HIRE_TEXT

    companion object {
        private const val IN_CLAUSE_CHUNK_SIZE = 1_000
        private const val TITLE_IN_BODY_LENGTH = 100
    }
}
