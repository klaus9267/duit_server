package duit.server.domain.volunteer.service

import com.ninjasquad.springmockk.MockkBean
import com.ninjasquad.springmockk.SpykBean
import duit.server.domain.volunteer.dto.source.VolunteerDetailResult
import duit.server.domain.volunteer.dto.source.VolunteerListing
import duit.server.domain.volunteer.dto.source.VolunteerListingBatch
import duit.server.domain.volunteer.entity.VolunteerSource
import duit.server.domain.volunteer.entity.VolunteerSyncTask
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import duit.server.domain.volunteer.support.VolunteerFixtures.TODAY
import duit.server.domain.volunteer.support.VolunteerFixtures.detail
import duit.server.domain.volunteer.support.VolunteerFixtures.v1365
import duit.server.domain.volunteer.support.VolunteerFixtures.vms
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.volunteer.v1365.V1365Client
import duit.server.infrastructure.external.volunteer.vms.VmsClient
import duit.server.infrastructure.external.volunteer.vms.VmsRecruitPageClient
import duit.server.support.IntegrationTestSupport
import io.mockk.every
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate

/**
 * 수집 작업의 성공·실패 기록. 작업은 임대(커밋하는 트랜잭션)를 잡고 돌아 테스트 트랜잭션 없이 돌리고 끝나면 지운다.
 * 외부 클라이언트만 바꿔 끼운다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("봉사 수집 작업 — 다 읽지 못한 실행은 실패로 남긴다")
class VolunteerSyncServiceIntegrationTest : IntegrationTestSupport() {

    @MockkBean
    private lateinit var v1365Client: V1365Client

    @MockkBean
    private lateinit var vmsClient: VmsClient

    @MockkBean
    private lateinit var vmsPageClient: VmsRecruitPageClient

    /** 실제 빈 그대로 두고 호출만 센다 (테스트에는 오류 웹훅이 없어 보내지 않는다) */
    @SpykBean
    private lateinit var discordService: DiscordService

    @Autowired
    private lateinit var syncService: VolunteerSyncService

    @Autowired
    private lateinit var states: VolunteerSyncStates

    @Autowired
    private lateinit var postingRepository: VolunteerPostingRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private fun v1365List(vararg listings: VolunteerListing, complete: Boolean = true) {
        every { v1365Client.fetchListings(any()) } returns VolunteerListingBatch(VolunteerSource.V1365, listings.toList(), complete)
    }

    private fun vmsList(vararg listings: VolunteerListing, complete: Boolean = true) {
        every { vmsClient.fetchOpen(any()) } returns VolunteerListingBatch(VolunteerSource.VMS, listings.toList(), complete)
    }

    private fun state(task: VolunteerSyncTask) = states.all()[task]

    @BeforeEach
    fun setUp() {
        every { v1365Client.configured } returns true
        every { vmsClient.configured } returns true
    }

    @AfterEach
    fun tearDown() {
        transactionTemplate.executeWithoutResult {
            listOf(
                "DELETE FROM volunteer_postings", "DELETE FROM volunteer_programs", "DELETE FROM volunteer_organizations",
                "DELETE FROM volunteer_centers", "DELETE FROM volunteer_sync_states", "DELETE FROM scheduler_leases",
            ).forEach { entityManager.createNativeQuery(it).executeUpdate() }
        }
    }

    @Nested
    @DisplayName("목록")
    inner class Listing {
        @Test
        fun `다 읽지 못한 목록은 읽은 만큼 반영하고 실패로 남긴다`() {
            v1365List(v1365("1"), complete = false)

            syncService.runNow(VolunteerSyncTask.V1365_LIST)

            val state = state(VolunteerSyncTask.V1365_LIST)!!
            assertThat(state.lastSucceededAt).isNull()
            assertThat(state.lastRunFailed).isTrue()
            assertThat(state.lastError).contains("다 읽지 못해")
            assertThat(postingRepository.findBySourceAndSourceId(VolunteerSource.V1365, "1")).isNotNull
        }

        @Test
        fun `잇달아 실패하면 Discord 는 처음 한 번만 알리고, 성공한 뒤 다시 실패하면 또 알린다`() {
            v1365List(complete = false)
            syncService.runNow(VolunteerSyncTask.V1365_LIST)
            syncService.runNow(VolunteerSyncTask.V1365_LIST)
            verify(exactly = 1) { discordService.sendServerErrorNotification(any(), any(), any(), any(), any()) }

            v1365List(v1365("1"))
            syncService.runNow(VolunteerSyncTask.V1365_LIST)
            v1365List(complete = false)
            syncService.runNow(VolunteerSyncTask.V1365_LIST)

            verify(exactly = 2) { discordService.sendServerErrorNotification(any(), any(), any(), any(), any()) }
        }

        @Test
        fun `알림 기준선은 두 목록을 모두 빠짐없이 읽은 뒤에 잡는다`() {
            v1365List(v1365("1"))
            vmsList(vms("10"), complete = false)
            syncService.runNow(VolunteerSyncTask.V1365_LIST)
            syncService.runNow(VolunteerSyncTask.VMS_LIST)

            syncService.runNow(VolunteerSyncTask.NOTIFY)
            assertThat(state(VolunteerSyncTask.NOTIFY)).isNull()

            vmsList(vms("10"))
            syncService.runNow(VolunteerSyncTask.VMS_LIST)
            syncService.runNow(VolunteerSyncTask.NOTIFY)
            assertThat(state(VolunteerSyncTask.NOTIFY)?.lastSucceededAt).isNotNull()
        }

        @Test
        fun `VMS 모집완료를 다 읽을 때까지 1년치 이력을 읽는다`() {
            val since = mutableListOf<LocalDate>()
            every { vmsClient.fetchClosed(capture(since), any()) } returns VolunteerListingBatch(VolunteerSource.VMS, emptyList(), complete = false)

            syncService.runNow(VolunteerSyncTask.VMS_CLOSED)
            syncService.runNow(VolunteerSyncTask.VMS_CLOSED)
            every { vmsClient.fetchClosed(capture(since), any()) } returns VolunteerListingBatch(VolunteerSource.VMS, emptyList(), complete = true)
            syncService.runNow(VolunteerSyncTask.VMS_CLOSED)
            syncService.runNow(VolunteerSyncTask.VMS_CLOSED)

            assertThat(since).containsExactly(TODAY.minusYears(1), TODAY.minusYears(1), TODAY.minusYears(1), TODAY.minusDays(30))
        }
    }

    @Nested
    @DisplayName("상세")
    inner class Detail {
        @BeforeEach
        fun postings() {
            v1365List(v1365("1"), v1365("2"), v1365("3"), v1365("4"), v1365("5"))
            syncService.runNow(VolunteerSyncTask.V1365_LIST)
        }

        @Test
        fun `오류가 세 번 잇달아 나면 출처 장애로 보고 멈춘다 — 공고의 실패 횟수로 세지 않는다`() {
            every { v1365Client.fetchDetail(any()) } throws IllegalStateException("upstream down")

            syncService.runNow(VolunteerSyncTask.V1365_DETAIL)

            verify(exactly = 3) { v1365Client.fetchDetail(any()) }
            assertThat(state(VolunteerSyncTask.V1365_DETAIL)!!.lastRunFailed).isTrue()
            assertThat(postingRepository.findAll().map { it.detailFailures }).containsOnly(0)
        }

        @Test
        fun `한 건만 오류면 그 공고의 실패로 세고 계속 읽는다`() {
            var calls = 0
            every { v1365Client.fetchDetail(any()) } answers {
                if (calls++ == 0) throw IllegalStateException("broken page") else VolunteerDetailResult.Found(detail())
            }

            syncService.runNow(VolunteerSyncTask.V1365_DETAIL)

            verify(exactly = 5) { v1365Client.fetchDetail(any()) }
            assertThat(state(VolunteerSyncTask.V1365_DETAIL)!!.lastSucceededAt).isNotNull()
            assertThat(postingRepository.findAll().map { it.detailFailures }).containsExactlyInAnyOrder(1, 0, 0, 0, 0)
        }
    }
}
