package duit.server.domain.jobapplication.service

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.NullNode
import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.alarm.entity.AlarmType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.jobapplication.support.SelectionNotices
import duit.server.domain.subscription.service.push.SubscriptionPush
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncCursor
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.dto.SyncResponse
import duit.server.domain.sync.service.SyncLedger
import duit.server.support.CommittedIntegrationTestSupport
import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalStateException
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.util.ReflectionTestUtils
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("JobApplicationFollower - 지원 일정을 공고에 맞추기 (실제 커밋)")
class JobApplicationFollowerIntegrationTest : CommittedIntegrationTestSupport() {

    @MockkBean
    private lateinit var pushSender: SubscriptionPushSender

    @Autowired
    private lateinit var follower: JobApplicationFollower

    @Autowired
    private lateinit var syncLedger: SyncLedger

    private val pushes = mutableListOf<SubscriptionPush>()

    private val today = LocalDate.now()
    private val document = today.plusDays(5)
    private val interview = today.plusDays(9)
    private val movedInterview = today.plusDays(11)

    private var nurse = 0L

    @BeforeEach
    fun setUp() {
        every { pushSender.sendAfterCommit(any()) } answers { pushes += firstArg<List<SubscriptionPush>>() }
        nurse = createUser()
    }

    @Test
    fun `공고에 날짜가 나오면 채우고, 모든 기기에 보내고, 알린다`() {
        val posting = posting()
        save(nurse, posting, JobApplicationDetail(appliedOn = today))
        val before = pull(nurse)

        rewrite(posting, SelectionNotices.of(documentResultOn = document, interviewOn = interview))
        follower.followPostings()

        val received = pull(nurse, before.cursor).changes.getValue("jobApplications").single()
        assertThat(received.key).isEqualTo(posting.toString())
        assertThat(received.value).isEqualTo(JobApplicationDetail(appliedOn = today, documentResultOn = document, interviewOn = interview))

        val alarm = messagesTo(nurse).single()
        assertThat(alarm.type).isEqualTo(AlarmType.JOB_APPLICATION_CHANGED)
        assertThat(alarm.title).isEqualTo("가람대학교병원 전형 일정이 나왔어요")
        assertThat(alarm.body).isEqualTo("서류 발표 ${text(document)} · 면접 ${text(interview)}")
        assertThat(pushes).containsExactly(
            SubscriptionPush(
                userId = nurse,
                title = alarm.title!!,
                body = alarm.body!!,
                data = mapOf(
                    "type" to "job_application_changed",
                    "jobPostingId" to posting.toString(),
                    "link" to "/job-applications/$posting",
                    "alarmId" to alarm.id.toString(),
                ),
            )
        )
    }

    @Test
    fun `공고가 그대로면 아무것도 하지 않는다`() {
        val posting = posting(SelectionNotices.of(documentResultOn = document))
        save(nurse, posting, JobApplicationDetail(documentResultOn = document))
        val silent = createUser().also { save(it, posting, JobApplicationDetail(documentResultManual = true)) }
        val before = listOf(nurse, silent).map { pull(it).cursor }

        follower.followPostings()

        assertThat(listOf(nurse, silent).map { pull(it).cursor }).isEqualTo(before)
        assertThat(listOf(nurse, silent).flatMap(::messagesTo)).isEmpty()
        assertThat(pushes).isEmpty()
    }

    @Test
    fun `또 바뀌면 있던 알람을 새 글로 다시 올린다`() {
        val posting = posting(SelectionNotices.of(interviewOn = interview))
        save(nurse, posting, JobApplicationDetail(interviewOn = interview))

        rewrite(posting, SelectionNotices.of(interviewOn = movedInterview))
        follower.followPostings()
        val first = messagesTo(nurse).single()
        markRead(first.id!!)

        rewrite(posting, SelectionNotices.of(interviewOn = document))
        val later = LocalDateTime.now().plusHours(3).truncatedTo(ChronoUnit.SECONDS)
        follower.followPostings(later)

        val again = messagesTo(nurse).single()
        assertThat(again.id).isEqualTo(first.id)
        assertThat(first.body).isEqualTo("면접 ${text(interview)} → ${text(movedInterview)}")
        assertThat(again.body).isEqualTo("면접 ${text(movedInterview)} → ${text(document)}")
        assertThat(again.isRead).isFalse()
        assertThat(again.createdAt).isEqualTo(later)
        assertThat(pushes).hasSize(2)
    }

    @Test
    fun `직접 넣은 날짜는 그대로 두고 다르다고 한 번만 알린다`() {
        val posting = posting(SelectionNotices.of(interviewOn = interview))
        val mine = JobApplicationDetail(interviewOn = today.plusDays(8), interviewManual = true)
        save(nurse, posting, mine)
        val before = pull(nurse).cursor

        rewrite(posting, SelectionNotices.of(interviewOn = movedInterview))
        repeat(2) { follower.followPostings() }

        assertThat(pull(nurse).applicationTo(posting)).isEqualTo(mine)
        assertThat(pull(nurse).cursor).isEqualTo(before)
        assertThat(messagesTo(nurse).single().title).isEqualTo("가람대학교병원 공고에 다른 날짜가 나왔어요")
        assertThat(pushes).hasSize(1)
    }

    @Test
    fun `알림을 껐거나 이미 지난 날이면 고치기만 한다`() {
        val posting = posting()
        val silent = createUser()
        save(silent, posting, JobApplicationDetail(alarm = false))
        val old = posting(closesOn = today.minusDays(20))
        save(nurse, old, JobApplicationDetail())

        rewrite(posting, SelectionNotices.of(interviewOn = interview))
        rewrite(old, SelectionNotices.of(documentResultOn = today.minusDays(1)))
        follower.followPostings()

        assertThat(pull(silent).applicationTo(posting)).isEqualTo(JobApplicationDetail(interviewOn = interview, alarm = false))
        assertThat(pull(nurse).applicationTo(old)).isEqualTo(JobApplicationDetail(documentResultOn = today.minusDays(1)))
        assertThat(messagesTo(silent) + messagesTo(nurse)).isEmpty()
    }

    @Test
    fun `목록에서 뺀 공고와 내려간 공고는 따라가지 않는다`() {
        val removed = posting()
        save(nurse, removed, JobApplicationDetail())
        save(nurse, removed, null)
        val closed = posting()
        save(nurse, closed, JobApplicationDetail())

        rewrite(removed, SelectionNotices.of(interviewOn = interview))
        rewrite(closed, SelectionNotices.of(interviewOn = interview), isActive = false)
        val before = pull(nurse).cursor
        follower.followPostings()

        assertThat(pull(nurse).cursor).isEqualTo(before)
        assertThat(messagesTo(nurse)).isEmpty()
    }

    @Test
    fun `공고 여럿이 바뀌면 곳마다 하나씩 알린다`() {
        val postings = listOf("가람대학교병원", "나래병원").map { posting(companyName = it) }
        postings.forEach { save(nurse, it, JobApplicationDetail()) }

        postings.forEach { rewrite(it, SelectionNotices.of(interviewOn = interview)) }
        follower.followPostings()

        assertThat(messagesTo(nurse).map { it.title }).containsExactlyInAnyOrder("가람대학교병원 전형 일정이 나왔어요", "나래병원 전형 일정이 나왔어요")
        assertThat(pushes.map { it.data["jobPostingId"] }).containsExactlyInAnyOrderElementsOf(postings.map(Long::toString))
    }

    @Test
    fun `한 사람이 실패해도 나머지는 맞추고, 끝에 실패를 알린다`() {
        val posting = posting()
        val nurses = listOf(nurse, createUser(), createUser()).onEach { save(it, posting, JobApplicationDetail()) }
        every { pushSender.sendAfterCommit(any()) } answers {
            val sent = firstArg<List<SubscriptionPush>>()
            check(sent.none { it.userId == nurses[1] }) { "보내지 못함" }
            pushes += sent
        }

        rewrite(posting, SelectionNotices.of(interviewOn = interview))
        assertThatIllegalStateException().isThrownBy { follower.followPostings() }.withMessage("보내지 못함")

        // 실패한 사람은 통째로 되돌아가 다음에 다시 한다
        assertThat(nurses.map { pull(it).applicationTo(posting)?.interviewOn }).containsExactly(interview, null, interview)
        assertThat(nurses.map { messagesTo(it).size }).containsExactly(1, 0, 1)

        every { pushSender.sendAfterCommit(any()) } answers { pushes += firstArg<List<SubscriptionPush>>() }
        follower.followPostings()
        assertThat(nurses.map { pull(it).applicationTo(posting)?.interviewOn }).containsOnly(interview)
        assertThat(pushes.map { it.userId }).containsExactlyInAnyOrderElementsOf(nurses)
    }

    private fun posting(notice: String? = null, closesOn: LocalDate = today, companyName: String = "가람대학교병원"): Long =
        createJobPosting(SelectionNotices.posting(notice, closesOn, companyName))

    /** 공고를 다시 모아 보니 글이 바뀌었다 */
    private fun rewrite(jobPostingId: Long, notice: String, isActive: Boolean = true) = transactionTemplate.executeWithoutResult {
        val posting = entityManager.find(JobPosting::class.java, jobPostingId)
        ReflectionTestUtils.setField(posting, "etcHopeCont", notice)
        posting.isActive = isActive
    }

    /** 앱에서 지원 일정에 적는다. [detail] 이 null 이면 목록에서 뺀다 */
    private fun save(userId: Long, jobPostingId: Long, detail: JobApplicationDetail?) {
        val now = System.currentTimeMillis()
        val value = detail?.let { objectMapper.valueToTree<JsonNode>(it) } ?: NullNode.instance
        val change = SyncChangeRequest(jobPostingId.toString(), now, value)
        val request = SyncRequest(cursor = pull(userId).cursor, sentAt = now, changes = mapOf("jobApplications" to listOf(change)))
        assertThat(syncLedger.exchange(userId, createDevice(userId).deviceId, request).rejected).isEmpty()
    }

    private fun pull(userId: Long, cursor: String? = null): SyncResponse = syncLedger.pull(userId, SyncCursor.parseOrNull(cursor))

    private fun SyncResponse.applicationTo(jobPostingId: Long): JobApplicationDetail? =
        changes["jobApplications"].orEmpty().single { it.key == jobPostingId.toString() }.value as JobApplicationDetail?

    private fun markRead(alarmId: Long) = transactionTemplate.executeWithoutResult {
        entityManager.createQuery("UPDATE Alarm a SET a.isRead = TRUE WHERE a.id = :id").setParameter("id", alarmId).executeUpdate()
    }

    private fun text(date: LocalDate) = "${date.monthValue}월 ${date.dayOfMonth}일"
}
