package duit.server.domain.jobapplication.service

import duit.server.domain.alarm.entity.Alarm
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.alarm.repository.AlarmRepository
import duit.server.domain.alarm.service.AlarmDelivery
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SelectionSchedule
import duit.server.domain.job.reading.SelectionScheduleReader
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.SelectionChange
import duit.server.domain.jobapplication.repository.JobApplicationRepository
import duit.server.domain.subscription.service.push.SubscriptionPushComposer
import duit.server.domain.sync.service.SyncEdit
import duit.server.domain.sync.service.SyncLedger
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

/**
 * 지원 일정의 날짜를 공고에 맞춘다. 공고를 모을 때마다 마지막에 한다 ([duit.server.domain.job.service.JobSyncService]).
 *
 * - 진행 중인 공고만 본다. 출처에서 내려간 공고는 바뀌어도 알 수 없다
 * - 바뀐 공고만이 아니라 지금 공고와 다른 지원을 모두 고친다. 앞선 실행이 도중에 멈췄어도 다음 실행이 이어서 맞춘다
 * - 한 사람씩 따로 커밋한다. 한 사람이 실패해도 나머지는 맞추고, 실패는 끝에 알린다
 * - 고친 날짜는 그 사람의 기기에 모두 보내고, 알림을 켜 두었으면 무엇이 바뀌었는지 알린다. 밤이면 아침에 알린다 ([AlarmDelivery])
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class JobApplicationFollower(
    private val jobApplicationRepository: JobApplicationRepository,
    private val jobPostingRepository: JobPostingRepository,
    private val alarmRepository: AlarmRepository,
    private val alarmDelivery: AlarmDelivery,
    private val syncLedger: SyncLedger,
    private val transactionTemplate: TransactionTemplate,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    private class ReadPosting(val posting: JobPosting, val schedule: SelectionSchedule)

    fun followPostings(now: LocalDateTime = LocalDateTime.now()) {
        val failures = jobApplicationRepository.findOpenJobPostingIds().chunked(POSTINGS_PER_READ).flatMap { followPostings(it, now) }
        failures.firstOrNull()?.let { throw it }
    }

    /** @return 맞추지 못한 사람마다 그 이유 */
    private fun followPostings(jobPostingIds: List<Long>, now: LocalDateTime): List<Exception> {
        val postings = jobPostingRepository.findAllWithCompanyByIdIn(jobPostingIds)
            .mapNotNull { posting -> SelectionScheduleReader.read(posting)?.let { ReadPosting(posting, it) } }
            .associateBy { it.posting.id!! }
        if (postings.isEmpty()) return emptyList()

        return jobApplicationRepository.findAllByJobPostingIdIn(postings.keys)
            .filter { it.isBehind(postings.getValue(it.jobPostingId).schedule) }
            .groupBy(JobApplication::userId, JobApplication::jobPostingId)
            .mapNotNull { (userId, ids) -> tryFollow(userId, ids.associateWith(postings::getValue), now) }
    }

    private fun tryFollow(userId: Long, postings: Map<Long, ReadPosting>, now: LocalDateTime): Exception? = try {
        transactionTemplate.executeRetryingDeadlock { syncLedger.edit(userId) { follow(it, postings, now) } }
        null
    } catch (_: EntityNotFoundException) {
        null // 그사이 탈퇴했다
    } catch (e: Exception) {
        log.error("지원 일정을 공고에 맞추지 못함 - userId: {}", userId, e)
        e
    }

    private fun follow(edit: SyncEdit, postings: Map<Long, ReadPosting>, now: LocalDateTime) {
        val userId = edit.user.id!!
        val news = jobApplicationRepository.findAllByUserIdAndJobPostingIdIn(userId, postings.keys)
            .filterNot { it.stamp.deleted }
            .mapNotNull { application ->
                val before = application.detail
                val changes = application.follow(postings.getValue(application.jobPostingId).schedule)
                if (application.detail != before) edit.mark(application)
                // 이미 지난 날은 고치기만 한다
                changes.filter { it.posted.last >= now.toLocalDate() }
                    .takeIf { it.isNotEmpty() && application.detail.alarm }
                    ?.let { application.jobPostingId to it }
            }
            .toMap()
        if (news.isEmpty()) return

        val previous = alarmRepository.findAllByUserIdAndJobPostingIdInAndType(userId, news.keys, AlarmType.JOB_APPLICATION_CHANGED)
            .associateBy { it.jobPosting!!.id!! }
        val alarms = news.map { (id, changes) -> alarmOf(edit, postings.getValue(id).posting, changes, previous[id], now) }
        alarmDelivery.deliver(alarms) { _, mine -> mine.map { SubscriptionPushComposer.single(it) } }
    }

    /** 같은 공고의 날짜가 또 바뀌면 있던 알람을 새 글로 다시 올린다 */
    private fun alarmOf(edit: SyncEdit, posting: JobPosting, changes: List<SelectionChange>, previous: Alarm?, now: LocalDateTime): Alarm {
        val title = JobApplicationTexts.title(posting, changes)
        val body = JobApplicationTexts.body(changes)
        val jobPostingId = posting.id!!
        return previous?.apply { raiseAgain(now, title, body) } ?: Alarm(
            user = edit.user,
            jobPosting = jobPostingRepository.getReferenceById(jobPostingId),
            type = AlarmType.JOB_APPLICATION_CHANGED,
            title = title,
            body = body,
            link = JobApplication.linkOf(jobPostingId),
        )
    }

    companion object {
        /** 공고 글이 길어 나눠 읽는다 */
        private const val POSTINGS_PER_READ = 200
    }
}
