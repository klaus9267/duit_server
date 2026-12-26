package duit.server.domain.jobapplication.service

import duit.server.domain.job.reading.SelectionScheduleReader
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.domain.jobapplication.entity.JobApplication
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.jobapplication.entity.JobApplicationId
import duit.server.domain.jobapplication.repository.JobApplicationRepository
import duit.server.domain.sync.service.SyncFullException
import duit.server.domain.sync.service.SyncStore
import duit.server.domain.user.entity.User
import org.springframework.data.domain.Limit
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component

/** 지원 일정. 키는 채용공고 ID 다 */
@Component
class JobApplicationStore(
    private val jobApplicationRepository: JobApplicationRepository,
    private val jobPostingRepository: JobPostingRepository,
) : SyncStore<JobApplicationDetail, JobApplication> {

    override val collections: Set<String> = setOf(JobApplication.COLLECTION)

    override fun valueType(collection: String): Class<JobApplicationDetail> = JobApplicationDetail::class.java

    override fun requireValidKey(collection: String, key: String) =
        require(JOB_POSTING_ID.matches(key)) { "key 는 채용공고 ID 여야 합니다" }

    override fun find(userId: Long, collection: String, keys: Collection<String>): List<JobApplication> =
        jobApplicationRepository.findAllByUserIdAndJobPostingIdIn(userId, keys.map(String::toLong))

    override fun findChanged(userId: Long, after: Long, upTo: Long, limit: Limit): List<JobApplication> =
        jobApplicationRepository.findChanged(userId, after, upTo, limit)

    override fun create(user: User, collection: String, key: String): JobApplication {
        val id = JobApplicationId(user.id!!, key.toLong())
        if (jobApplicationRepository.countByUserId(id.userId) >= MAX_APPLICATIONS) throw SyncFullException("지원 일정에는 ${MAX_APPLICATIONS}곳까지 넣을 수 있습니다")
        val posting = requireNotNull(jobPostingRepository.findByIdOrNull(id.jobPostingId)) { "없는 채용공고입니다" }
        return jobApplicationRepository.save(JobApplication(id, user, SelectionScheduleReader.read(posting)))
    }

    override fun read(row: JobApplication): JobApplicationDetail = row.detail

    override fun write(row: JobApplication, value: JobApplicationDetail?) {
        row.detail = value ?: JobApplicationDetail()
    }

    companion object {
        /** 지운 것까지 센다 */
        const val MAX_APPLICATIONS = 500
        private val JOB_POSTING_ID = Regex("[1-9][0-9]{0,17}")
    }
}
