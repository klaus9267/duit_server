package duit.server.domain.jobapplication.entity

import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionSchedule
import duit.server.domain.job.entity.SelectionStep
import duit.server.domain.sync.entity.SyncedRow
import duit.server.domain.user.entity.User
import jakarta.persistence.*
import java.io.Serializable

/**
 * 지원하려는 공고 하나와 그 뒤에 기다리는 날들. 붙었는지 떨어졌는지는 묻지 않는다. 목록에서 빼면 지울 뿐이다.
 * 공고를 내려도 회원의 기록은 남아야 하므로 공고는 외래키 없이 ID 로만 가리킨다
 */
@Entity
@Table(
    name = "job_applications",
    indexes = [
        Index(name = "idx_job_applications_user_revision", columnList = "user_id, revision"),
        Index(name = "idx_job_applications_job_posting", columnList = "job_posting_id"),
    ],
)
class JobApplication(
    @EmbeddedId
    private val id: JobApplicationId,

    user: User,

    postingSchedule: SelectionSchedule?,

    @Embedded
    var detail: JobApplicationDetail = JobApplicationDetail(),
) : SyncedRow<JobApplicationId>(user) {

    /** 공고에 적혀 있던 날짜. 지금 공고와 견주어 바뀐 것만 알린다 */
    @Embedded
    @AttributeOverrides(
        AttributeOverride(name = "documentResultOn", column = Column(name = "posting_document_result_on")),
        AttributeOverride(name = "interviewOn", column = Column(name = "posting_interview_on")),
        AttributeOverride(name = "interviewUntil", column = Column(name = "posting_interview_until")),
        AttributeOverride(name = "finalResultOn", column = Column(name = "posting_final_result_on")),
    )
    var postingSchedule: SelectionSchedule? = postingSchedule
        protected set

    val userId: Long
        get() = id.userId

    val jobPostingId: Long
        get() = id.jobPostingId

    override val collection: String
        get() = COLLECTION

    override val key: String
        get() = jobPostingId.toString()

    override fun getId(): JobApplicationId = id

    /** [follow] 하면 달라질 것이 있는지 */
    fun isBehind(current: SelectionSchedule): Boolean =
        changesIn(current).isNotEmpty() || postingSchedule != current.orElse(postingSchedule)

    /**
     * 공고에 지금 적힌 날짜([current])를 따라간다. 직접 정한 날짜는 그대로 두고 공고에 다른 날짜가 나왔다고만 돌려준다.
     * 공고에서 없어진 날짜는 읽지 못한 것일 수 있어 그대로 둔다. @return 본인에게 알릴 것
     */
    fun follow(current: SelectionSchedule): List<SelectionChange> {
        val changes = changesIn(current)
        changes.filterNot(SelectionChange::kept).forEach { detail = detail.withPostingDay(it.step, it.posted) }
        postingSchedule = current.orElse(postingSchedule)
        return changes
    }

    private fun changesIn(current: SelectionSchedule): List<SelectionChange> = SelectionStep.entries.mapNotNull { step ->
        val posted = current[step] ?: return@mapNotNull null
        val mine = detail[step]
        when {
            posted == mine -> null
            // 공고에 이 날짜가 적혀 있는 것을 보고도 다르게 정했다
            detail.isManual(step) && posted == postingSchedule?.get(step) -> null
            else -> SelectionChange(step, mine, posted, kept = detail.isManual(step) && mine != null)
        }
    }

    companion object {
        const val COLLECTION = "jobApplications"

        /** 알림을 눌렀을 때 앱에서 열 곳 */
        fun linkOf(jobPostingId: Long): String = "/job-applications/$jobPostingId"
    }
}

@Embeddable
data class JobApplicationId(
    val userId: Long,
    val jobPostingId: Long,
) : Serializable

/** 공고에 새로 나왔거나 달라진 날짜. [kept] 면 직접 넣은 날짜([mine])를 그대로 두었다 */
data class SelectionChange(
    val step: SelectionStep,
    val mine: SelectionDay?,
    val posted: SelectionDay,
    val kept: Boolean,
)
