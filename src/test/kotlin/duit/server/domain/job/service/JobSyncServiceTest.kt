package duit.server.domain.job.service

import duit.server.domain.deadline.service.PostingChangeNotificationService
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.entity.SourceType
import duit.server.domain.jobapplication.service.JobApplicationFollower
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.job.JobFetcher
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("JobSyncService 단위 테스트")
class JobSyncServiceTest {

    private lateinit var work24Fetcher: JobFetcher
    private lateinit var alioFetcher: JobFetcher
    private lateinit var writer: JobSyncWriter
    private lateinit var postingChangeNotificationService: PostingChangeNotificationService
    private lateinit var jobApplicationFollower: JobApplicationFollower
    private lateinit var discordService: DiscordService
    private lateinit var syncService: JobSyncService

    private val work24Batch = JobFetchBatch(emptyList(), setOf("K1"), isCompleteSnapshot = true)
    private val alioBatch = JobFetchBatch(emptyList(), setOf("ALIO-1"), isCompleteSnapshot = true)

    @BeforeEach
    fun setUp() {
        work24Fetcher = mockk { every { sourceType } returns SourceType.WORK24 }
        alioFetcher = mockk { every { sourceType } returns SourceType.ALIO }
        writer = mockk(relaxed = true)
        postingChangeNotificationService = mockk(relaxed = true)
        jobApplicationFollower = mockk(relaxed = true)
        discordService = mockk(relaxed = true)

        every { work24Fetcher.fetchAll() } returns work24Batch
        every { alioFetcher.fetchAll() } returns alioBatch
        every { writer.write(SourceType.WORK24, work24Batch, any()) } returns JobSyncOutcome(listOf(1L, 2L), listOf(changeOf(11L)))
        every { writer.write(SourceType.ALIO, alioBatch, any()) } returns JobSyncOutcome(listOf(3L), listOf(changeOf(12L)))
        every { writer.refreshDuplicates() } returns mapOf(3L to 1L)

        // 주입 순서와 상관없이 고용24부터 반영하는지 보려고 잡알리오를 먼저 넣는다
        syncService = JobSyncService(
            listOf(alioFetcher, work24Fetcher), writer, postingChangeNotificationService, jobApplicationFollower, discordService,
        )
    }

    private fun changeOf(jobPostingId: Long) = JobPostingChange(jobPostingId, deadline = null, requirementsChanged = true)

    @Test
    fun `우선 출처인 고용24부터 반영하고 중복 판정 후 새 공고와 바뀐 공고를 알린다`() {
        syncService.syncAll()

        verifyOrder {
            writer.write(SourceType.WORK24, work24Batch, any())
            writer.write(SourceType.ALIO, alioBatch, any())
            writer.refreshDuplicates()
            writer.notifyCreated(listOf(1L, 2L, 3L), mapOf(3L to 1L))
            // 겹친 공고는 출처를 모두 반영해야 가릴 수 있어 한 번에 넘긴다
            postingChangeNotificationService.notifyJobPostingsChanged(listOf(changeOf(11L), changeOf(12L)))
            jobApplicationFollower.followPostings(any())
        }
        verify(exactly = 0) { discordService.sendServerErrorNotification(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `수집을 기다리지 않고 먼저 공고의 특징을 묶음마다 다시 읽는다`() {
        every { writer.findIdsToReadTraits() } returns (1L..1_100L).toList()

        syncService.syncAll()

        verifyOrder {
            writer.refreshTraits((1L..500L).toList())
            writer.refreshTraits((501L..1_000L).toList())
            writer.refreshTraits((1_001L..1_100L).toList())
            work24Fetcher.fetchAll()
        }
    }

    @Test
    fun `특징을 다시 읽다 실패해도 수집은 한다`() {
        every { writer.findIdsToReadTraits() } throws IllegalStateException("traits down")

        syncService.syncAll()

        verify(exactly = 1) { writer.write(SourceType.WORK24, work24Batch, any()) }
        verify(exactly = 1) {
            discordService.sendServerErrorNotification(
                errorCode = "JOB_SYNC_TRAITS_ERROR",
                message = "traits down",
                path = "JobSync/traits",
                timestamp = any(),
                exception = any(),
            )
        }
    }

    @Test
    fun `한 출처의 수집이 실패해도 다른 출처는 반영하고 실패를 알린다`() {
        every { alioFetcher.fetchAll() } throws IllegalStateException("ALIO down")

        syncService.syncAll()

        verify(exactly = 1) { writer.write(SourceType.WORK24, work24Batch, any()) }
        verify(exactly = 0) { writer.write(SourceType.ALIO, any(), any()) }
        verify(exactly = 1) { writer.notifyCreated(listOf(1L, 2L), mapOf(3L to 1L)) }
        verify(exactly = 1) { postingChangeNotificationService.notifyJobPostingsChanged(listOf(changeOf(11L))) }
        verify(exactly = 1) {
            discordService.sendServerErrorNotification(
                errorCode = "JOB_SYNC_ERROR",
                message = "ALIO down",
                path = "JobSync/ALIO",
                timestamp = any(),
                exception = any(),
            )
        }
    }

    @Test
    fun `snapshot 급감으로 비활성화를 건너뛰면 트랜잭션 밖에서 알린다`() {
        every { writer.write(SourceType.WORK24, work24Batch, any()) } returns JobSyncOutcome(
            createdIds = emptyList(),
            snapshotDrop = SnapshotDrop(snapshotSize = 700, missingActiveCount = 1_354, currentActiveCount = 1_354),
        )

        syncService.syncAll()

        verify(exactly = 1) {
            discordService.sendServerErrorNotification(
                errorCode = "JOB_SYNC_SNAPSHOT_DROP",
                message = match {
                    it.contains("snapshot=700") &&
                        it.contains("missingActive=1354") &&
                        it.contains("currentActive=1354")
                },
                path = "JobSync/WORK24/active-snapshot",
                timestamp = any(),
                exception = any(),
            )
        }
    }

    @Test
    fun `새 공고 알림이 실패해도 바뀐 공고는 알린다`() {
        every { writer.notifyCreated(any(), any()) } throws IllegalStateException("notify failed")

        syncService.syncAll()

        verify(exactly = 1) { postingChangeNotificationService.notifyJobPostingsChanged(listOf(changeOf(11L), changeOf(12L))) }
    }

    @Test
    fun `바뀐 공고 알림이 실패하면 알리고 지원 일정은 맞춘다`() {
        every { postingChangeNotificationService.notifyJobPostingsChanged(any()) } throws IllegalStateException("change failed")

        syncService.syncAll()

        verify(exactly = 1) { jobApplicationFollower.followPostings(any()) }
        verify(exactly = 1) {
            discordService.sendServerErrorNotification(
                errorCode = "JOB_SYNC_CHANGE_NOTIFY_ERROR",
                message = "change failed",
                path = "JobSync/change-notify",
                timestamp = any(),
                exception = any(),
            )
        }
    }

    @Test
    fun `지원 일정을 맞추지 못하면 알리고 동기화는 끝낸다`() {
        every { jobApplicationFollower.followPostings(any()) } throws IllegalStateException("applications failed")

        syncService.syncAll()

        verify(exactly = 1) {
            discordService.sendServerErrorNotification(
                errorCode = "JOB_SYNC_APPLICATION_ERROR",
                message = "applications failed",
                path = "JobSync/applications",
                timestamp = any(),
                exception = any(),
            )
        }
    }

    @Test
    fun `중복 판정이 실패해도 새 공고 알림은 보낸다`() {
        every { writer.refreshDuplicates() } throws IllegalStateException("dedup failed")

        syncService.syncAll()

        verify(exactly = 1) { writer.notifyCreated(listOf(1L, 2L, 3L), emptyMap()) }
        verify(exactly = 1) {
            discordService.sendServerErrorNotification(
                errorCode = "JOB_SYNC_DUPLICATE_ERROR",
                message = "dedup failed",
                path = "JobSync/duplicates",
                timestamp = any(),
                exception = any(),
            )
        }
    }
}
