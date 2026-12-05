package duit.server.domain.job.service

import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.support.IntegrationTestSupport
import duit.server.support.JdbcCallCounter
import duit.server.support.JdbcCallCounterConfig
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 동기화 반영의 SQL 수. 예전에는 공고마다 공고 1번, 회사 1~2번을 따로 읽어 고용24 541건에 SELECT 가 1,000개를 넘었다.
 * 묶음 조회로 바꾼 뒤에는 바뀐 것 없는 재동기화의 SQL 수가 공고 수와 상관없이 같아야 한다.
 * 트랜잭션 단위 SQL 을 세야 하므로 테스트 트랜잭션 밖에서 돌리고 만든 행은 직접 지운다.
 */
@Import(JdbcCallCounterConfig::class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("채용공고 동기화 SQL 수")
class JobSyncQueryCountIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: JobSyncWriter

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private val prefix = "QC-${System.nanoTime()}-"

    @AfterEach
    fun deleteCommittedRows() {
        transactionTemplate.executeWithoutResult {
            val ids = entityManager.createQuery("SELECT p.id FROM JobPosting p WHERE p.wantedAuthNo LIKE :prefix", Long::class.javaObjectType)
                .setParameter("prefix", "$prefix%")
                .resultList
            if (ids.isNotEmpty()) {
                entityManager.createNativeQuery("DELETE FROM job_posting_corp_attach_list WHERE job_posting_id IN (:ids)").setParameter("ids", ids).executeUpdate()
                entityManager.createNativeQuery("DELETE FROM job_posting_keyword_list WHERE job_posting_id IN (:ids)").setParameter("ids", ids).executeUpdate()
                entityManager.createQuery("DELETE FROM JobPosting p WHERE p.id IN :ids").setParameter("ids", ids).executeUpdate()
            }
            entityManager.createQuery("DELETE FROM Company c WHERE c.businessNumber LIKE :prefix").setParameter("prefix", "$prefix%").executeUpdate()
            entityManager.createQuery("DELETE FROM JobSyncState s").executeUpdate()
        }
    }

    private fun batch(size: Int): JobFetchBatch {
        val deadline = LocalDate.now().plusDays(10).atStartOfDay()
        val results = (1..size).map { index ->
            JobFetchResult(
                externalId = "$prefix$index",
                isActive = true,
                detail = JobPostingWork24Detail(
                    wantedTitle = "간호사 채용 $index",
                    jobsCd = "304000",
                    expiresAt = deadline,
                    postedAt = deadline.minusDays(20),
                ),
                company = CompanyFetchResult(businessNumber = "$prefix$index", corpNm = "병원 $index"),
            )
        }
        return JobFetchBatch(results, results.mapTo(mutableSetOf(), JobFetchResult::externalId), isCompleteSnapshot = true)
    }

    private fun statementsToResync(size: Int): Int {
        val batch = batch(size)
        writer.write(SourceType.WORK24, batch, LocalDateTime.now())

        JdbcCallCounter.reset()
        writer.write(SourceType.WORK24, batch, LocalDateTime.now())
        return JdbcCallCounter.snapshot()["prepareStatement"] ?: 0
    }

    @Test
    fun `바뀐 것 없는 재동기화의 SQL 수는 공고 수와 상관없다`() {
        val small = statementsToResync(20)
        deleteCommittedRows()
        val large = statementsToResync(80)

        assertThat(large).isEqualTo(small)
        assertThat(large).isLessThanOrEqualTo(12)
    }
}
