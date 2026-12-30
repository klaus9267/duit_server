package duit.server.domain.job.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.reading.JobTraitReader
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate

@DisplayName("채용공고 기관 종류·경력·근무 필터")
open class JobPostingTraitFilterIntegrationTest : IntegrationTestSupport() {

    @BeforeEach
    fun setUpPostings() {
        persist("대학 신규", company = "듀잇대학교병원", career = "신입", hours = "3교대")
        persist("의원 외래", company = "듀잇내과의원", career = "경력 (최소3년) 필수", hours = "상근")
        persist("요양병원 전담", company = "듀잇요양병원", title = "나이트 전담 간호사", career = "경력")
        persist("요양원", company = "듀잇요양원", hours = "데이 07:00~15:00, 이브닝 14:00~22:00")
        persist("기업 보건실", company = "듀잇전자", hours = "협의")
        // 전환 중 이전 버전 서버가 넣은, 아직 읽지 않은 공고
        entityManager.persist(posting("아직 읽지 않음", company = "듀잇병원"))
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `고르지 않으면 아직 읽지 않은 공고까지 모두 나온다`() {
        assertThat(labels()).hasSize(6)
    }

    @Test
    fun `기관 종류는 고른 것 중 하나면 된다`() {
        assertThat(labels("facilityTypes" to "HOSPITAL")).containsExactlyInAnyOrder("대학 신규", "의원 외래")
        assertThat(labels("facilityTypes" to "CARE_HOSPITAL", "facilityTypes" to "CARE_FACILITY"))
            .containsExactlyInAnyOrder("요양병원 전담", "요양원")
        assertThat(labels("facilityTypes" to "OTHER")).containsExactly("기업 보건실")
    }

    @Test
    fun `경력은 고른 것 중 하나라도 지원할 수 있으면 된다`() {
        assertThat(labels("careers" to "ENTRY")).containsExactlyInAnyOrder("대학 신규", "요양원", "기업 보건실")
        assertThat(labels("careers" to "THREE_TO_FIVE")).containsExactlyInAnyOrder("의원 외래", "요양병원 전담")
        assertThat(labels("careers" to "TEN_PLUS")).containsExactly("요양병원 전담")
        assertThat(labels("careers" to "GRADUATE", "careers" to "THREE_TO_FIVE")).hasSize(5)
    }

    @Test
    fun `근무는 고른 것만으로 일할 수 있어야 하고, 근무를 모르는 공고는 빠진다`() {
        assertThat(labels("shifts" to "DAY")).containsExactly("의원 외래")
        assertThat(labels("shifts" to "DAY", "shifts" to "EVENING")).containsExactlyInAnyOrder("의원 외래", "요양원")
        assertThat(labels("shifts" to "NIGHT")).containsExactly("요양병원 전담")
        assertThat(labels("shifts" to "DAY", "shifts" to "EVENING", "shifts" to "NIGHT"))
            .containsExactlyInAnyOrder("대학 신규", "의원 외래", "요양병원 전담", "요양원")
    }

    @Test
    fun `여러 조건은 모두 맞아야 하고 다른 조건과 함께 쓴다`() {
        assertThat(labels("facilityTypes" to "HOSPITAL", "careers" to "THREE_TO_FIVE", "shifts" to "DAY")).containsExactly("의원 외래")
        assertThat(labels("facilityTypes" to "HOSPITAL", "searchKeyword" to "대학교병원")).containsExactly("대학 신규")
    }

    @Test
    fun `목록과 상세가 기관 종류를 준다`() {
        val listed = list().single { it["relJobsNm"].asText() == "요양원" }
        assertThat(listed["facilityType"].asText()).isEqualTo("CARE_FACILITY")

        val detail = mockMvc.perform(get("/api/v1/job-postings/${listed["id"].asLong()}"))
            .andExpect(status().isOk).andReturn().response.contentAsString
        assertThat(objectMapper.readTree(detail)["facilityType"].asText()).isEqualTo("CARE_FACILITY")
    }

    @Test
    fun `모르는 값은 400`() {
        listOf("facilityTypes" to "SCHOOL", "careers" to "VETERAN", "shifts" to "MIDDAY").forEach { (name, value) ->
            mockMvc.perform(get("/api/v1/job-postings").param(name, value)).andExpect(status().isBadRequest)
        }
    }

    /** 기대값을 읽기 쉽게 [label] 을 관련 직종 칸에 적는다 */
    private fun posting(
        label: String,
        company: String,
        title: String = "간호사 모집",
        career: String? = null,
        hours: String? = null,
    ): JobPosting = TestFixtures.jobPosting(title = title, companyName = company).apply {
        relJobsNm = label
        jobCont = null
        enterTpNm = career
        workdayWorkhrCont = hours
    }

    private fun persist(label: String, company: String, title: String = "간호사 모집", career: String? = null, hours: String? = null) {
        val posting = posting(label, company, title, career, hours)
        posting.changeTraits(JobTraitReader.read(posting, LocalDate.now()))
        entityManager.persist(posting)
    }

    private fun labels(vararg params: Pair<String, String>): List<String> = list(*params).map { it["relJobsNm"].asText() }

    private fun list(vararg params: Pair<String, String>): List<JsonNode> {
        val request = get("/api/v1/job-postings").param("size", "50")
        params.forEach { (name, value) -> request.param(name, value) }
        return objectMapper.readTree(
            mockMvc.perform(request).andExpect(status().isOk).andReturn().response.contentAsString
        )["content"].toList()
    }
}
