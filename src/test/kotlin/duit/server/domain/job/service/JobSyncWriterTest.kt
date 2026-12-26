package duit.server.domain.job.service

import duit.server.domain.job.dto.JobDeadline
import duit.server.domain.job.dto.JobDeadlineChange
import duit.server.domain.job.dto.JobPostingChange
import duit.server.domain.job.dto.JobPostingDuplicateCandidate
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.JobSyncState
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.repository.JobCompanyRepository
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.domain.job.repository.JobSyncStateRepository
import duit.server.domain.subscription.service.SubscriptionNotificationService
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Optional

@DisplayName("JobSyncWriter 단위 테스트")
class JobSyncWriterTest {

    private lateinit var companyRepository: JobCompanyRepository
    private lateinit var repository: JobPostingRepository
    private lateinit var syncStateRepository: JobSyncStateRepository
    private lateinit var notificationService: SubscriptionNotificationService
    private lateinit var writer: JobSyncWriter

    private val snapshotStartedAt = LocalDateTime.of(2026, 11, 16, 9, 0)
    private var nextId = 100L

    @BeforeEach
    fun setUp() {
        companyRepository = mockk(relaxed = true)
        repository = mockk(relaxed = true)
        syncStateRepository = mockk(relaxed = true)
        notificationService = mockk(relaxed = true)

        every { repository.findAllByWantedAuthNoIn(any()) } returns emptyList()
        every { repository.save(any()) } answers { withId(firstArg()) }
        every { companyRepository.findAllByBusinessNumberIn(any()) } returns emptyList()
        every { companyRepository.findAllByCorpNmIn(any()) } returns emptyList()
        every { companyRepository.save(any<Company>()) } answers { firstArg() }
        every { syncStateRepository.findById(any<SourceType>()) } returns Optional.empty()
        every { syncStateRepository.save(any<JobSyncState>()) } answers { firstArg() }

        writer = JobSyncWriter(companyRepository, repository, syncStateRepository, notificationService, mockk(relaxed = true))
    }

    // 저장되면 IDENTITY 로 id 가 붙는 것을 흉내 낸다
    private fun withId(posting: JobPosting) = JobPosting(
        id = nextId++,
        wantedAuthNo = posting.wantedAuthNo,
        sourceType = posting.sourceType,
        isActive = posting.isActive,
    ).apply { updateWork24Detail(JobPostingWork24Detail(wantedTitle = posting.wantedTitle), posting.company) }

    private fun fetchResult(
        externalId: String = "K123456",
        title: String = "간호사 채용",
        companyName: String? = "테스트병원",
        businessNumber: String? = null,
        isActive: Boolean = true,
        reperNm: String? = null,
    ) = JobFetchResult(
        externalId = externalId,
        isActive = isActive,
        detail = JobPostingWork24Detail(wantedTitle = title, jobsCd = "304000", workRegion = "서울특별시 강남구"),
        company = CompanyFetchResult(businessNumber = businessNumber, corpNm = companyName, reperNm = reperNm),
    )

    private fun batch(
        vararg postings: JobFetchResult,
        activeExternalIds: Set<String> = postings.mapTo(mutableSetOf(), JobFetchResult::externalId),
        isCompleteSnapshot: Boolean = false,
    ) = JobFetchBatch(postings.toList(), activeExternalIds, isCompleteSnapshot)

    private fun existingPosting(wantedAuthNo: String = "K123456", title: String = "기존 제목") = JobPosting(
        id = 1L,
        wantedAuthNo = wantedAuthNo,
    ).apply { updateWork24Detail(JobPostingWork24Detail(wantedTitle = title), Company(corpNm = "기존병원")) }

    @Nested
    @DisplayName("write()")
    inner class WriteTests {

        @Test
        fun `신규 공고는 출처와 함께 저장하고 새 활성 공고 ID 를 돌려준다`() {
            val saved = slot<JobPosting>()
            every { repository.save(capture(saved)) } answers { withId(saved.captured) }

            val outcome = writer.write(
                SourceType.ALIO,
                batch(fetchResult(externalId = "ALIO-1"), fetchResult(externalId = "ALIO-2", isActive = false)),
                snapshotStartedAt,
            )

            assertThat(saved.captured.sourceType).isEqualTo(SourceType.ALIO)
            assertThat(outcome.createdIds).hasSize(1)
            verify(exactly = 2) { repository.save(any()) }
        }

        @Test
        fun `기존 공고는 한 번에 조회해 상세를 갱신한다`() {
            val existing = existingPosting()
            every { repository.findAllByWantedAuthNoIn(listOf("K123456")) } returns listOf(existing)

            val outcome = writer.write(
                SourceType.WORK24,
                batch(fetchResult(title = "변경된 제목", companyName = "새병원", isActive = false)),
                snapshotStartedAt,
            )

            verify(exactly = 0) { repository.save(any()) }
            assertThat(outcome.createdIds).isEmpty()
            assertThat(existing.wantedTitle).isEqualTo("변경된 제목")
            assertThat(existing.company?.corpNm).isEqualTo("새병원")
            assertThat(existing.isActive).isFalse()
        }

        @Test
        fun `한 묶음에 같은 공고가 두 번 오면 한 번만 저장한다`() {
            writer.write(
                SourceType.WORK24,
                batch(fetchResult(title = "앞"), fetchResult(title = "뒤")),
                snapshotStartedAt,
            )

            verify(exactly = 1) { repository.save(match { it.wantedTitle == "뒤" }) }
        }

        @Test
        fun `사업자등록번호가 있으면 회사를 사업자번호로 찾고 회사명과 상세를 반영한다`() {
            val company = Company(businessNumber = "123-45-67890", corpNm = "기존병원")
            every { companyRepository.findAllByBusinessNumberIn(listOf("123-45-67890")) } returns listOf(company)

            writer.write(
                SourceType.WORK24,
                batch(fetchResult(companyName = "변경된병원명", businessNumber = "123-45-67890", reperNm = "홍길동")),
                snapshotStartedAt,
            )

            verify(exactly = 0) { companyRepository.save(any<Company>()) }
            assertThat(company.corpNm).isEqualTo("변경된병원명")
            assertThat(company.reperNm).isEqualTo("홍길동")
        }

        @Test
        fun `사업자번호가 다른 동명 회사는 가져가지 않고 새 회사를 만든다`() {
            val otherCompany = Company(id = 7L, businessNumber = "999-99-99999", corpNm = "서울요양원")
            every { companyRepository.findAllByCorpNmIn(listOf("서울요양원")) } returns listOf(otherCompany)

            writer.write(
                SourceType.WORK24,
                batch(fetchResult(companyName = "서울요양원", businessNumber = "111-11-11111")),
                snapshotStartedAt,
            )

            assertThat(otherCompany.businessNumber).isEqualTo("999-99-99999")
            verify(exactly = 1) {
                companyRepository.save(match<Company> { it.businessNumber == "111-11-11111" && it.corpNm == "서울요양원" })
            }
        }

        @Test
        fun `사업자번호가 없는 기관은 이름이 같은 기존 회사를 쓰고 한 묶음 안에서는 한 번만 만든다`() {
            val existing = Company(id = 3L, businessNumber = "123-45-67890", corpNm = "국립중앙의료원")
            every { companyRepository.findAllByCorpNmIn(listOf("국립중앙의료원", "근로복지공단")) } returns listOf(existing)
            val saved = mutableListOf<JobPosting>()
            every { repository.save(capture(saved)) } answers { withId(saved.last()) }

            writer.write(
                SourceType.ALIO,
                batch(
                    fetchResult(externalId = "ALIO-1", companyName = "국립중앙의료원"),
                    fetchResult(externalId = "ALIO-2", companyName = "근로복지공단"),
                    fetchResult(externalId = "ALIO-3", companyName = "근로복지공단"),
                ),
                snapshotStartedAt,
            )

            assertThat(saved[0].company).isSameAs(existing)
            assertThat(saved[1].company).isSameAs(saved[2].company)
            verify(exactly = 1) { companyRepository.save(any<Company>()) }
        }

        @Test
        fun `완전한 snapshot 이면 같은 출처에서 사라진 공고만 비활성화한다`() {
            every { repository.countBySourceTypeAndIsActiveTrue(SourceType.ALIO) } returns 4
            every { repository.countMissingActivePostings(SourceType.ALIO, setOf("ALIO-1", "ALIO-2"), snapshotStartedAt) } returns 2

            writer.write(
                SourceType.ALIO,
                batch(fetchResult(externalId = "ALIO-1"), activeExternalIds = setOf("ALIO-1", "ALIO-2"), isCompleteSnapshot = true),
                snapshotStartedAt,
            )

            verify(exactly = 1) {
                repository.deactivateMissingActivePostings(SourceType.ALIO, setOf("ALIO-1", "ALIO-2"), snapshotStartedAt)
            }
            verify(exactly = 0) { repository.deactivateMissingActivePostings(SourceType.WORK24, any(), any()) }
        }

        @Test
        fun `불완전하거나 비어 있는 snapshot 이면 비활성화하지 않는다`() {
            writer.write(SourceType.WORK24, batch(fetchResult(), isCompleteSnapshot = false), snapshotStartedAt)
            writer.write(SourceType.WORK24, batch(activeExternalIds = emptySet(), isCompleteSnapshot = true), snapshotStartedAt)

            verify(exactly = 0) { repository.deactivateMissingActivePostings(any(), any(), any()) }
        }

        @Test
        fun `활성 공고 절반 넘게 사라지면 비활성화하지 않고 급감 정보를 돌려준다`() {
            val replacementIds = (1..700).mapTo(mutableSetOf()) { "NEW-$it" }
            every { repository.countBySourceTypeAndIsActiveTrue(SourceType.WORK24) } returns 1_354
            every { repository.countMissingActivePostings(SourceType.WORK24, replacementIds, snapshotStartedAt) } returns 1_354

            val outcome = writer.write(
                SourceType.WORK24,
                batch(activeExternalIds = replacementIds, isCompleteSnapshot = true),
                snapshotStartedAt,
            )

            verify(exactly = 0) { repository.deactivateMissingActivePostings(any(), any(), any()) }
            assertThat(outcome.snapshotDrop).isEqualTo(SnapshotDrop(700, 1_354, 1_354))
        }
    }

    @Nested
    @DisplayName("write() 가 돌려주는 바뀐 공고")
    inner class ChangedPostingsTests {

        private val closesOn = LocalDate.now().plusDays(10)

        private fun detail(closesOn: LocalDate) = JobPostingWork24Detail(
            wantedTitle = "간호사 채용",
            receiptCloseDt = closesOn.format(DateTimeFormatter.BASIC_ISO_DATE),
            expiresAt = closesOn.atStartOfDay(),
        )

        private fun stored(id: Long, isActive: Boolean = true) =
            JobPosting(id = id, wantedAuthNo = "K-$id", isActive = isActive).apply { updateWork24Detail(detail(closesOn)) }

        private fun fetched(id: Long, closesOn: LocalDate = this.closesOn, isActive: Boolean = true) =
            fetchResult(externalId = "K-$id", isActive = isActive).copy(detail = detail(closesOn))

        private fun changesAfter(stored: List<JobPosting>, fetched: List<JobFetchResult>): List<JobPostingChange> {
            every { repository.findAllByWantedAuthNoIn(any()) } returns stored
            return writer.write(SourceType.WORK24, batch(*fetched.toTypedArray()), snapshotStartedAt).changes
        }

        @Test
        fun `덮어쓰기 전의 마감과 견줘 바뀐 공고만 돌려주고, 공고에는 새 마감을 넣는다`() {
            val postings = listOf(stored(1L), stored(2L))

            val changes = changesAfter(postings, listOf(fetched(1L, closesOn = closesOn.plusDays(7)), fetched(2L)))

            assertThat(changes).containsExactly(
                JobPostingChange(
                    jobPostingId = 1L,
                    deadline = JobDeadlineChange(
                        before = JobDeadline(CloseType.FIXED, closesOn),
                        after = JobDeadline(CloseType.FIXED, closesOn.plusDays(7)),
                    ),
                    requirementsChanged = false,
                )
            )
            assertThat(postings.first().expiresAt).isEqualTo(closesOn.plusDays(7).atStartOfDay())
        }

        @Test
        fun `새 공고와 내려간 공고, 다시 올라온 공고는 바뀐 공고로 보지 않는다`() {
            val extended = closesOn.plusDays(7)

            val changes = changesAfter(
                stored = listOf(stored(1L), stored(2L, isActive = false)),
                fetched = listOf(
                    fetched(1L, closesOn = extended, isActive = false),
                    fetched(2L, closesOn = extended),
                    fetched(3L, closesOn = extended),
                ),
            )

            assertThat(changes).isEmpty()
        }

        @ParameterizedTest(name = "진행 중 {1}건 중 {0}건이 바뀌면 {2}건을 알린다")
        @CsvSource(
            "20, 20, 20", // 20건까지는 모두 바뀌어도 알린다
            "21, 21, 0",
            "21, 69, 0",
            "21, 70, 21", // 30% 까지는 알린다
            "60, 200, 60",
            "61, 200, 0",
        )
        fun `한꺼번에 너무 많이 바뀌면 공고가 아니라 수집한 글이 달라진 것으로 보고 하나도 알리지 않는다`(
            changed: Int,
            active: Int,
            reported: Int,
        ) {
            val ids = (1L..active)

            val changes = changesAfter(
                stored = ids.map(::stored),
                fetched = ids.map { fetched(it, closesOn = if (it <= changed) closesOn.plusDays(1) else closesOn) },
            )

            assertThat(changes).hasSize(reported)
        }

        @Test
        fun `내려간 공고와 새 공고는 바뀐 비율을 셀 때 넣지 않는다`() {
            val changes = changesAfter(
                stored = (1L..100L).map(::stored),
                // 진행 중으로 남은 30건 중 21건이 바뀌었다. 전체 200건으로 세면 11% 라 그냥 넘어간다
                fetched = (1L..200L).map {
                    fetched(it, closesOn = if (it <= 21L) closesOn.plusDays(1) else closesOn, isActive = it !in 31L..100L)
                },
            )

            assertThat(changes).isEmpty()
        }

        @Test
        fun `공고를 읽기 전에 출처를 잠가 두 서버가 같은 변경을 함께 보지 않는다`() {
            changesAfter(listOf(stored(1L)), listOf(fetched(1L)))

            verifyOrder {
                syncStateRepository.lock(SourceType.WORK24)
                repository.findAllByWantedAuthNoIn(any())
            }
        }
    }

    @Nested
    @DisplayName("refreshDuplicates()")
    inner class RefreshDuplicatesTests {

        private val deadline = LocalDateTime.of(2026, 11, 17, 0, 0)
        private val posted = LocalDateTime.of(2026, 11, 2, 0, 0)

        private fun alio(id: Long, duplicateOfId: Long? = null, title: String = "대한적십자사 인천사할린동포복지회관 계약직원(간호사) 채용 공고") =
            JobPostingDuplicateCandidate(id, title, "대한적십자사", posted, deadline, duplicateOfId)

        private val work24 = JobPostingDuplicateCandidate(
            id = 10L,
            title = "대한적십자사 인천사할린동포복지회관 비정규직(간호사) 직원채용을 아래와 같이 공고합니다.",
            companyName = "인천사할린동포복지회관",
            postedAt = posted,
            expiresAt = deadline,
        )

        @Test
        fun `겹치는 잡알리오 공고에 고용24 공고 ID 를 표시하고 겹치지 않게 된 공고는 표시를 지운다`() {
            every { repository.findActiveDuplicateCandidates(SourceType.ALIO) } returns listOf(
                alio(id = 1L),
                alio(id = 2L, duplicateOfId = 10L, title = "[울산혈액원] 비정규직 초단시간 간호사 모집 공고"),
                alio(id = 3L, duplicateOfId = 10L),
            )
            every {
                repository.findActiveDuplicateTargets(
                    listOf(SourceType.WORK24),
                    setOf(deadline),
                    posted.minusDays(3),
                    posted.plusDays(3),
                    emptySet(),
                )
            } returns listOf(work24)

            val duplicates = writer.refreshDuplicates()

            assertThat(duplicates).isEqualTo(mapOf(1L to 10L, 3L to 10L))
            verify(exactly = 1) { repository.updateDuplicateOf(listOf(1L), 10L) }
            verify(exactly = 1) { repository.updateDuplicateOf(listOf(2L), null) }
            verify(exactly = 2) { repository.updateDuplicateOf(any(), any()) }
        }

        @Test
        fun `활성 공고가 없는 출처는 우선 출처 공고를 조회하지 않는다`() {
            every { repository.findActiveDuplicateCandidates(any()) } returns emptyList()

            assertThat(writer.refreshDuplicates()).isEmpty()
            verify(exactly = 0) { repository.findActiveDuplicateTargets(any(), any(), any(), any(), any()) }
        }

        private fun hospital(id: Long, hints: Set<Long>, expiresAt: LocalDateTime? = deadline, duplicateOfId: Long? = null) =
            JobPostingDuplicateCandidate(
                id = id,
                title = "2027년 신규간호사 채용 공고",
                companyName = "서울아산병원",
                postedAt = posted,
                expiresAt = expiresAt,
                duplicateOfId = duplicateOfId,
                duplicateHintIds = hints,
            )

        @Test
        fun `병원 공고는 고용24와 잡알리오를 함께 보고, 겹친 잡알리오 공고를 가리키면 그 공고가 겹친 고용24 공고로 잇는다`() {
            every { repository.findActiveDuplicateCandidates(SourceType.ALIO) } returns listOf(alio(id = 1L))
            every {
                repository.findActiveDuplicateTargets(listOf(SourceType.WORK24), any(), any(), any(), any())
            } returns listOf(work24)
            // 30: 잡알리오 1을 같은 공고라고 알려 준 병원 공고, 31: 알려 준 공고가 없고 규칙으로도 겹치지 않는 병원 공고
            every { repository.findActiveDuplicateCandidates(SourceType.HOSPITAL) } returns listOf(
                hospital(id = 30L, hints = setOf(1L)),
                hospital(id = 31L, hints = emptySet(), duplicateOfId = 10L),
            )
            every {
                repository.findActiveDuplicateTargets(
                    listOf(SourceType.WORK24, SourceType.ALIO),
                    setOf(deadline),
                    posted.minusDays(3),
                    posted.plusDays(3),
                    setOf(1L),
                )
            } returns listOf(work24, alio(id = 1L, duplicateOfId = 10L))

            val duplicates = writer.refreshDuplicates()

            assertThat(duplicates).isEqualTo(mapOf(1L to 10L, 30L to 10L))
            verify(exactly = 1) { repository.updateDuplicateOf(listOf(30L), 10L) }
            verify(exactly = 1) { repository.updateDuplicateOf(listOf(31L), null) }
        }

        @Test
        fun `다른 병원 공고의 짝으로 알려 준 공고는 같은 병원의 다른 부서 공고와 제목만으로 묶지 않는다`() {
            fun posting(id: Long, title: String, hints: Set<Long> = emptySet(), duplicateOfId: Long? = null) =
                JobPostingDuplicateCandidate(id, title, "동군산병원", posted, deadline, duplicateOfId, duplicateHintIds = hints)

            every { repository.findActiveDuplicateCandidates(SourceType.HOSPITAL) } returns listOf(
                posting(30L, "2026년 동군산병원 QPS부 채용공고", hints = setOf(20L)),
                posting(31L, "2026년 동군산병원 간호부 간호사(경력직) 채용공고", duplicateOfId = 20L),
            )
            every { repository.findActiveDuplicateTargets(any(), any(), any(), any(), any()) } returns
                listOf(posting(20L, "동군산병원 QPS부 간호사 모집"))

            assertThat(writer.refreshDuplicates()).isEqualTo(mapOf(30L to 20L))
            verify(exactly = 1) { repository.updateDuplicateOf(listOf(31L), null) }
        }

        @Test
        fun `알려 준 공고라도 기간이 맞지 않으면 따르지 않는다`() {
            every { repository.findActiveDuplicateCandidates(SourceType.HOSPITAL) } returns listOf(
                hospital(id = 30L, hints = setOf(20L), expiresAt = deadline.plusDays(30)),
            )
            every { repository.findActiveDuplicateTargets(any(), any(), any(), any(), any()) } returns listOf(
                JobPostingDuplicateCandidate(20L, "2027년 신규간호사 채용", "서울아산병원", posted, deadline),
            )

            assertThat(writer.refreshDuplicates()).isEmpty()
            verify(exactly = 0) { repository.updateDuplicateOf(any(), any()) }
        }
    }

    @Nested
    @DisplayName("notifyCreated()")
    inner class NotifyCreatedTests {

        private fun posting(id: Long, isActive: Boolean = true) = JobPosting(id = id, wantedAuthNo = "P-$id", isActive = isActive)

        @BeforeEach
        fun stubLoading() {
            every { repository.fetchKeywordLists(any()) } returns emptyList()
        }

        @Test
        fun `같은 공고는 한 번만 알리고 새 공고를 한 번에 넘긴다`() {
            every { repository.findAllWithCompanyByIdIn(any()) } answers {
                firstArg<Collection<Long>>().map { posting(it) }
            }
            val notified = slot<List<JobPosting>>()
            every { notificationService.notifyOnJobPostingsCreated(capture(notified)) } returns Unit

            // 1: 새 고용24 공고, 2: 1과 겹치는 새 잡알리오 공고 (숨김)
            // 3: 새 고용24 공고인데 이전 동기화에서 이미 알린 잡알리오 공고 9와 겹침, 4: 겹치지 않는 새 잡알리오 공고
            writer.notifyCreated(listOf(1L, 2L, 3L, 4L), mapOf(2L to 1L, 9L to 3L))

            verify(exactly = 1) { repository.findAllWithCompanyByIdIn(listOf(1L, 4L)) }
            verify(exactly = 1) { repository.fetchKeywordLists(listOf(1L, 4L)) }
            verify(exactly = 1) { notificationService.notifyOnJobPostingsCreated(any()) }
            assertThat(notified.captured.map { it.id }).containsExactly(1L, 4L)
        }

        @Test
        fun `그 사이 비활성화된 공고는 알리지 않는다`() {
            every { repository.findAllWithCompanyByIdIn(any()) } returns listOf(posting(1L), posting(4L, isActive = false))
            val notified = slot<List<JobPosting>>()
            every { notificationService.notifyOnJobPostingsCreated(capture(notified)) } returns Unit

            writer.notifyCreated(listOf(1L, 4L), emptyMap())

            assertThat(notified.captured.map { it.id }).containsExactly(1L)
        }

        @Test
        fun `새 공고가 없으면 조회하지 않는다`() {
            writer.notifyCreated(emptyList(), emptyMap())
            // 모두 이미 알린 공고와 겹쳐도 조회하지 않는다
            writer.notifyCreated(listOf(2L), mapOf(2L to 1L))

            verify(exactly = 0) { repository.findAllWithCompanyByIdIn(any()) }
            verify(exactly = 0) { notificationService.notifyOnJobPostingsCreated(any()) }
        }
    }
}
