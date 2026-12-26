package duit.server.domain.jobapplication.service

import com.ninjasquad.springmockk.MockkBean
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.jobapplication.entity.JobApplicationDetail
import duit.server.domain.jobapplication.support.SelectionNotices
import duit.server.domain.subscription.service.push.SubscriptionPushSender
import duit.server.domain.sync.dto.SyncChangeRequest
import duit.server.domain.sync.dto.SyncRequest
import duit.server.domain.sync.service.SyncLedger
import duit.server.domain.user.repository.UserRepository
import duit.server.support.MySqlIntegrationTestSupport
import io.mockk.every
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod.DELETE
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("JobApplicationFollower (MySQL) - 겹친 실행")
class JobApplicationFollowerMySqlTest : MySqlIntegrationTestSupport() {

    @MockkBean
    private lateinit var pushSender: SubscriptionPushSender

    @Autowired
    private lateinit var follower: JobApplicationFollower

    @Autowired
    private lateinit var syncLedger: SyncLedger

    @Autowired
    private lateinit var userRepository: UserRepository

    private val today = LocalDate.now()
    private val interviewOn = today.plusDays(9)

    @BeforeEach
    fun setUp() {
        every { pushSender.sendAfterCommit(any()) } returns Unit
    }

    @Test
    fun `맞추는 일이 겹치고 그 사이 본인이 고쳐도 한 번만 알리고 아무것도 잃지 않는다`() {
        val nurses = List(4) { createUser() }
        val posting = createJobPosting(SelectionNotices.posting())
        nurses.forEach { save(it, posting, JobApplicationDetail()) }
        rewrite(posting, SelectionNotices.of(interviewOn = interviewOn))

        concurrently(3 + nurses.size) { index ->
            if (index < 3) follower.followPostings()
            else save(nurses[index - 3], posting, JobApplicationDetail(appliedOn = today))
        }.forEach { it.getOrThrow() }
        // 고친 것이 먼저 닿았든 나중에 닿았든, 다음 실행까지 마치면 모두 같다
        follower.followPostings()

        assertThat(nurses).allSatisfy { nurse ->
            val stored = syncLedger.pull(nurse, null).changes.getValue("jobApplications").single().value as JobApplicationDetail
            assertThat(stored.appliedOn).isEqualTo(today)
            assertThat(stored.interviewOn).isEqualTo(interviewOn)
            assertThat(messagesTo(nurse)).hasSize(1)
        }
    }

    @Test
    fun `그 사이 탈퇴한 사람은 건너뛰고 나머지를 맞춘다`() {
        val nurses = List(6) { createUser() }
        val posting = createJobPosting(SelectionNotices.posting())
        nurses.forEach { save(it, posting, JobApplicationDetail()) }
        rewrite(posting, SelectionNotices.of(interviewOn = interviewOn))
        val (leaving, staying) = nurses.partition { nurses.indexOf(it) % 2 == 0 }

        concurrently(1 + leaving.size) { index ->
            if (index == 0) follower.followPostings()
            else call(DELETE, "/api/v1/users", leaving[index - 1]).andExpect(status().isNoContent)
        }.forEach { it.getOrThrow() }

        assertThat(leaving.filter(userRepository::existsById)).isEmpty()
        assertThat(staying.map { messagesTo(it).size }).containsOnly(1)
    }

    private fun rewrite(jobPostingId: Long, notice: String) = transactionTemplate.executeWithoutResult {
        ReflectionTestUtils.setField(entityManager.find(JobPosting::class.java, jobPostingId), "etcHopeCont", notice)
    }

    /** 앱은 바꾼 칸만 보낸다 */
    private fun save(userId: Long, jobPostingId: Long, detail: JobApplicationDetail) {
        val now = System.currentTimeMillis()
        val changed = objectMapper.createObjectNode().apply { detail.appliedOn?.let { put("appliedOn", it.toString()) } }
        val request = SyncRequest(sentAt = now, changes = mapOf("jobApplications" to listOf(SyncChangeRequest(jobPostingId.toString(), now, changed))))
        assertThat(syncLedger.exchange(userId, createDevice(userId).deviceId, request).rejected).isEmpty()
    }
}
