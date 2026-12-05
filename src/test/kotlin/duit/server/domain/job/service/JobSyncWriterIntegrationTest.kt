package duit.server.domain.job.service

import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.entity.SourceType
import duit.server.domain.job.repository.JobPostingRepository
import duit.server.support.IntegrationTestSupport
import duit.server.infrastructure.external.job.dto.CompanyFetchResult
import duit.server.infrastructure.external.job.dto.JobFetchBatch
import duit.server.infrastructure.external.job.dto.JobFetchResult
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@DisplayName("JobSyncWriter 통합 테스트")
class JobSyncWriterIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var writer: JobSyncWriter

    @Autowired
    private lateinit var jobPostingRepository: JobPostingRepository

    private val deadline = LocalDate.now().plusDays(7).atStartOfDay()
    private val posted = LocalDate.now().minusDays(2).atStartOfDay()

    private fun work24(externalId: String, title: String, companyName: String) = JobFetchResult(
        externalId = externalId,
        isActive = true,
        detail = JobPostingWork24Detail(
            wantedTitle = title,
            jobsCd = "304000",
            receiptCloseDt = deadline.format(DateTimeFormatter.BASIC_ISO_DATE),
            expiresAt = deadline,
            postedAt = posted,
        ),
        company = CompanyFetchResult(businessNumber = "biz-$externalId", corpNm = companyName),
    )

    private fun alio(serialNumber: Long, title: String, institutionName: String) = JobFetchResult(
        externalId = "ALIO-$serialNumber",
        isActive = true,
        detail = JobPostingWork24Detail(
            jobsNm = "간호사",
            wantedTitle = title,
            receiptCloseDt = deadline.format(DateTimeFormatter.BASIC_ISO_DATE),
            expiresAt = deadline,
            postedAt = posted,
            regionCd = "R3011",
            empTpCd = "R1040",
        ),
        company = CompanyFetchResult(corpNm = institutionName),
    )

    private fun complete(vararg results: JobFetchResult) =
        JobFetchBatch(results.toList(), results.mapTo(mutableSetOf(), JobFetchResult::externalId), isCompleteSnapshot = true)

    // 저장한 공고의 updatedAt 보다 뒤여야 누락 공고 비활성화 대상이 된다
    private fun later() = LocalDateTime.now().plusMinutes(1)

    @Test
    fun `출처별로 반영하고 고용24와 겹치는 잡알리오 공고를 목록에서 숨겼다가 고용24 공고가 내려가면 다시 보인다`() {
        val work24Created = writer.write(
            SourceType.WORK24,
            complete(
                work24("K-SAKHALIN", "대한적십자사 인천사할린동포복지회관 비정규직(간호사) 직원채용을 아래와 같이 공고합니다.", "인천사할린동포복지회관"),
                work24("K-OTHER", "부평 요양병원 간호사 모집", "부평요양병원"),
            ),
            later(),
        ).createdIds
        val alioCreated = writer.write(
            SourceType.ALIO,
            complete(
                alio(306545, "대한적십자사 인천사할린동포복지회관 계약직원(간호사) 채용 공고_육아휴직 대체", "대한적십자사"),
                alio(306804, "인천혈액원 비정규직 한시적근로 간호사 모집 공고", "대한적십자사"),
            ),
            later(),
        ).createdIds
        assertThat(work24Created).hasSize(2)
        assertThat(alioCreated).hasSize(2)

        val sakhalinWork24 = jobPostingRepository.findAllByWantedAuthNoIn(listOf("K-SAKHALIN")).single()
        val sakhalinAlio = jobPostingRepository.findAllByWantedAuthNoIn(listOf("ALIO-306545")).single()
        assertThat(sakhalinAlio.sourceType).isEqualTo(SourceType.ALIO)

        assertThat(writer.refreshDuplicates()).isEqualTo(mapOf(sakhalinAlio.id to sakhalinWork24.id))
        assertThat(listedAuthNos("인천")).containsExactlyInAnyOrder("K-SAKHALIN", "ALIO-306804")

        // 고용24 snapshot 에서 사할린 공고가 빠지면 고용24 공고만 내려가고, 잡알리오 공고는 다시 목록에 나온다
        writer.write(SourceType.WORK24, complete(work24("K-OTHER", "부평 요양병원 간호사 모집", "부평요양병원")), later())
        assertThat(jobPostingRepository.findById(sakhalinAlio.id!!).orElseThrow().isActive).isTrue()

        assertThat(writer.refreshDuplicates()).isEmpty()
        assertThat(jobPostingRepository.findById(sakhalinAlio.id!!).orElseThrow().duplicateOfId).isNull()
        assertThat(listedAuthNos("인천")).containsExactlyInAnyOrder("ALIO-306545", "ALIO-306804")
    }

    private fun listedAuthNos(searchKeyword: String): List<String> {
        val body = mockMvc.perform(get("/api/v1/job-postings").param("searchKeyword", searchKeyword).param("size", "50"))
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString
        return objectMapper.readTree(body).get("content").map { it.get("wantedAuthNo").asText() }
    }
}
