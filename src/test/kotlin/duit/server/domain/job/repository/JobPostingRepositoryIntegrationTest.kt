package duit.server.domain.job.repository

import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName("JobPostingRepository 통합 테스트")
class JobPostingRepositoryIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var jobPostingRepository: JobPostingRepository

    @Test
    fun `active snapshot에서 누락된 활성 공고만 비활성화한다`() {
        val retained = jobPostingRepository.save(JobPosting(wantedAuthNo = "K-RETAINED"))
        val missing = jobPostingRepository.save(JobPosting(wantedAuthNo = "K-MISSING"))
        val alreadyInactive = jobPostingRepository.save(
            JobPosting(wantedAuthNo = "K-INACTIVE", isActive = false)
        )
        val reconciledAt = LocalDateTime.now().plusMinutes(1).withNano(0)

        assertThat(
            jobPostingRepository.countMissingActivePostings(
                sourceType = SourceType.WORK24,
                activeExternalIds = setOf(retained.wantedAuthNo),
                snapshotStartedAt = reconciledAt,
            )
        ).isEqualTo(1)

        val deactivated = jobPostingRepository.deactivateMissingActivePostings(
            sourceType = SourceType.WORK24,
            activeExternalIds = setOf(retained.wantedAuthNo),
            snapshotStartedAt = reconciledAt,
        )

        assertThat(deactivated).isEqualTo(1)
        assertThat(jobPostingRepository.findById(retained.id!!).orElseThrow().isActive).isTrue()
        jobPostingRepository.findById(missing.id!!).orElseThrow().also {
            assertThat(it.isActive).isFalse()
            assertThat(it.updatedAt).isEqualTo(reconciledAt)
        }
        jobPostingRepository.findById(alreadyInactive.id!!).orElseThrow().also {
            assertThat(it.isActive).isFalse()
            assertThat(it.updatedAt).isNotEqualTo(reconciledAt)
        }
    }

    @Test
    fun `한 출처의 active snapshot 은 다른 출처 공고를 비활성화하지 않는다`() {
        val work24 = jobPostingRepository.save(JobPosting(wantedAuthNo = "K-WORK24"))
        val alio = jobPostingRepository.save(TestFixtures.alioJobPosting(serialNumber = 1L))
        val reconciledAt = LocalDateTime.now().plusMinutes(1).withNano(0)

        assertThat(jobPostingRepository.countBySourceTypeAndIsActiveTrue(SourceType.WORK24)).isEqualTo(1)
        assertThat(
            jobPostingRepository.countMissingActivePostings(SourceType.WORK24, setOf("K-OTHER"), reconciledAt)
        ).isEqualTo(1)

        jobPostingRepository.deactivateMissingActivePostings(SourceType.WORK24, setOf("K-OTHER"), reconciledAt)

        assertThat(jobPostingRepository.findById(work24.id!!).orElseThrow().isActive).isFalse()
        assertThat(jobPostingRepository.findById(alio.id!!).orElseThrow().isActive).isTrue()
    }

    @Test
    fun `snapshot 시작 후 갱신된 공고는 오래된 snapshot으로 비활성화하지 않는다`() {
        val retained = jobPostingRepository.save(JobPosting(wantedAuthNo = "K-RETAINED-NEWER"))
        val concurrentlyUpdated = jobPostingRepository.save(JobPosting(wantedAuthNo = "K-UPDATED-NEWER"))
        entityManager.flush()

        val snapshotStartedAt = LocalDateTime.now().withNano(0)
        val newerUpdatedAt = snapshotStartedAt.plusMinutes(1)
        entityManager.createQuery(
            "UPDATE JobPosting jobPosting SET jobPosting.updatedAt = :updatedAt WHERE jobPosting.id = :id"
        )
            .setParameter("updatedAt", newerUpdatedAt)
            .setParameter("id", concurrentlyUpdated.id)
            .executeUpdate()
        entityManager.clear()

        assertThat(
            jobPostingRepository.countMissingActivePostings(
                sourceType = SourceType.WORK24,
                activeExternalIds = setOf(retained.wantedAuthNo),
                snapshotStartedAt = snapshotStartedAt,
            )
        ).isZero()

        val deactivated = jobPostingRepository.deactivateMissingActivePostings(
            sourceType = SourceType.WORK24,
            activeExternalIds = setOf(retained.wantedAuthNo),
            snapshotStartedAt = snapshotStartedAt,
        )

        assertThat(deactivated).isZero()
        jobPostingRepository.findById(concurrentlyUpdated.id!!).orElseThrow().also {
            assertThat(it.isActive).isTrue()
            assertThat(it.updatedAt).isEqualTo(newerUpdatedAt)
        }
    }

    private val deadline = LocalDateTime.of(2026, 11, 17, 0, 0)
    private val posted = LocalDateTime.of(2026, 11, 2, 0, 0)

    private fun work24(
        wantedAuthNo: String,
        expiresAt: LocalDateTime?,
        postedAt: LocalDateTime = posted,
        isActive: Boolean = true,
        jobsCd: String = "304000",
    ) = jobPostingRepository.save(
        JobPosting(wantedAuthNo = wantedAuthNo, isActive = isActive).apply {
            updateWork24Detail(
                JobPostingWork24Detail(wantedTitle = wantedAuthNo, expiresAt = expiresAt, postedAt = postedAt, jobsCd = jobsCd),
                company = TestFixtures.company(corpNm = "기관-$wantedAuthNo"),
            )
        }
    )

    @Test
    fun `중복 판정 대상은 마감일이 같거나 마감일 없이 등록일 범위 안인 같은 출처 활성 공고만 고른다`() {
        val sameDeadline = work24("K-SAME", deadline)
        val openEndedInRange = work24("K-OPEN-IN", null, posted.plusDays(1))
        work24("K-OPEN-OUT", null, posted.plusDays(10))
        work24("K-OTHER-DEADLINE", deadline.plusDays(1))
        work24("K-INACTIVE", deadline, isActive = false)
        // 간호사 직종이 아니라 목록에 없는 고용24 공고
        work24("K-NOT-NURSE", deadline, jobsCd = "023000")
        jobPostingRepository.save(TestFixtures.alioJobPosting(serialNumber = 2L, postedAt = posted, expiresAt = deadline))
        entityManager.flush()
        entityManager.clear()

        val targets = jobPostingRepository.findActiveDuplicateTargets(
            sourceTypes = listOf(SourceType.WORK24),
            expiresAts = setOf(deadline),
            postedFrom = posted.minusDays(3),
            postedTo = posted.plusDays(3),
        )

        assertThat(targets.map { it.id }).containsExactlyInAnyOrder(sameDeadline.id, openEndedInRange.id)
        assertThat(targets.first { it.id == sameDeadline.id }.companyName).isEqualTo("기관-K-SAME")
        assertThat(jobPostingRepository.findActiveDuplicateCandidates(SourceType.ALIO).map { it.title })
            .containsExactly("국립중앙의료원 신규간호사 채용 공고")
    }

    @Test
    fun `알려 준 공고는 기간이 달라도 대상에 넣고, 후보는 알려 준 공고 ID 를 함께 읽는다`() {
        val hinted = work24("K-HINTED", deadline.plusDays(2))
        work24("K-NOT-HINTED", deadline.plusDays(2))
        val alio = jobPostingRepository.save(TestFixtures.alioJobPosting(serialNumber = 4L, postedAt = posted, expiresAt = deadline))
        jobPostingRepository.save(
            JobPosting(wantedAuthNo = "HOSP-0123456789abcdef01234567", sourceType = SourceType.HOSPITAL).apply {
                updateWork24Detail(JobPostingWork24Detail(wantedTitle = "신규간호사 채용", expiresAt = deadline, postedAt = posted))
                duplicateHintIds = setOf(hinted.id!!, alio.id!!)
            }
        )
        jobPostingRepository.save(
            JobPosting(wantedAuthNo = "HOSP-0123456789abcdef01234568", sourceType = SourceType.HOSPITAL).apply {
                updateWork24Detail(JobPostingWork24Detail(wantedTitle = "경력간호사 채용", expiresAt = deadline, postedAt = posted))
            }
        )
        entityManager.flush()
        entityManager.clear()

        val candidates = jobPostingRepository.findActiveDuplicateCandidates(SourceType.HOSPITAL).associateBy { it.title }
        assertThat(candidates.getValue("신규간호사 채용").duplicateHintIds).containsExactlyInAnyOrder(hinted.id, alio.id)
        assertThat(candidates.getValue("경력간호사 채용").duplicateHintIds).isEmpty()

        val targets = jobPostingRepository.findActiveDuplicateTargets(
            sourceTypes = listOf(SourceType.WORK24, SourceType.ALIO),
            expiresAts = setOf(deadline),
            postedFrom = posted.minusDays(3),
            postedTo = posted.plusDays(3),
            ids = setOf(hinted.id!!),
        )
        assertThat(targets.map { it.id }).containsExactlyInAnyOrder(hinted.id, alio.id)
    }

    @Test
    fun `중복 표시는 updatedAt 을 바꾸지 않는다`() {
        val alio = jobPostingRepository.save(TestFixtures.alioJobPosting(serialNumber = 3L))
        entityManager.flush()
        entityManager.clear()
        val updatedAt = jobPostingRepository.findById(alio.id!!).orElseThrow().updatedAt

        jobPostingRepository.updateDuplicateOf(listOf(alio.id!!), 42L)

        jobPostingRepository.findById(alio.id!!).orElseThrow().also {
            assertThat(it.duplicateOfId).isEqualTo(42L)
            assertThat(it.updatedAt).isEqualTo(updatedAt)
        }
    }
}
