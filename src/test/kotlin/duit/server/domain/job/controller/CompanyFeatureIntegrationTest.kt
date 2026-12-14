package duit.server.domain.job.controller

import duit.server.domain.job.entity.Company
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.subscription.entity.Subscription
import duit.server.domain.subscription.entity.SubscriptionType
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

/**
 * 회사 북마크 기능: 회사 찾기, 회사 상세의 진행 중 공고 수·북마크 수·새 공고 알림, 회사별 공고 목록.
 * "진행 중 공고" 는 채용 목록과 같은 기준이다 (활성, 간호 직종, 마감 전, 고용24와 겹치는 잡알리오 공고 제외).
 */
@DisplayName("회사 찾기·상세·회사별 공고 통합 테스트")
class CompanyFeatureIntegrationTest : IntegrationTestSupport() {

    private lateinit var user: User
    private lateinit var busy: Company      // 진행 중 공고 2건
    private lateinit var quiet: Company     // 진행 중 공고 1건 (+ 보이지 않는 공고들)
    private lateinit var dormant: Company   // 진행 중 공고 없음

    @BeforeEach
    fun setUp() {
        user = TestFixtures.user(nickname = "회사찾기유저", providerId = "company-feature-user").also(entityManager::persist)
        busy = TestFixtures.company(corpNm = "한빛대학교병원").also(entityManager::persist)
        quiet = TestFixtures.company(corpNm = "새솔요양병원").also(entityManager::persist)
        dormant = TestFixtures.company(corpNm = "한빛 의원").also(entityManager::persist)

        posting(busy, "병동 간호사")
        posting(busy, "중환자실 간호사")
        val visible = posting(quiet, "외래 간호사")
        // 아래는 목록에 보이지 않는 공고라 세지 않는다
        posting(quiet, "마감된 공고", expiresAt = LocalDateTime.now().minusDays(1))
        posting(quiet, "내려간 공고", isActive = false)
        posting(quiet, "간호 직종이 아닌 고용24 공고", jobsCd = "023000")
        posting(dormant, "지난 공고", isActive = false)
        TestFixtures.alioJobPosting(title = "겹치는 잡알리오 공고", duplicateOfId = visible.id).also {
            it.changeCompany(quiet)
            entityManager.persist(it)
        }

        entityManager.flush()
        entityManager.clear()
    }

    @Nested
    @DisplayName("GET /api/v1/companies - 회사 찾기")
    inner class Search {

        @Test
        fun `키워드가 없으면 진행 중 공고가 있는 회사만 공고 많은 순으로`() {
            mockMvc.perform(get("/api/v1/companies"))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("한빛대학교병원", "새솔요양병원")))
                .andExpect(jsonPath("$.content[*].activeJobPostingCount").value(contains(2, 1)))
                .andExpect(jsonPath("$.pageInfo.totalElements").value(2))
        }

        @Test
        fun `키워드는 띄어쓰기를 무시하고, 이름이 키워드로 시작하는 회사가 먼저, 공고가 없는 회사도 나온다`() {
            mockMvc.perform(get("/api/v1/companies").param("keyword", "한빛 "))
                .andExpect(status().isOk)
                // "한빛의원" 과 "한빛대학교병원" 모두 "한빛" 으로 시작 → 공고 많은 순
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("한빛대학교병원", "한빛 의원")))
                .andExpect(jsonPath("$.content[1].activeJobPostingCount").value(0))

            mockMvc.perform(get("/api/v1/companies").param("keyword", "한빛의원"))
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("한빛 의원")))

            mockMvc.perform(get("/api/v1/companies").param("keyword", "요양"))
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("새솔요양병원")))
        }

        @Test
        fun `이름과 키워드의 공백은 종류(줄바꿈 없는 공백, 전각 공백, 탭)와 상관없이 똑같이 무시한다`() {
            TestFixtures.company(corpNm = "다온\u00A0재활\u3000요양\t병원").also(entityManager::persist)
            entityManager.flush()

            mockMvc.perform(get("/api/v1/companies").param("keyword", "다온 재활요양병원"))
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("다온\u00A0재활\u3000요양\t병원")))

            // 한글 입력기의 전각 공백
            mockMvc.perform(get("/api/v1/companies").param("keyword", "한빛\u3000의원"))
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("한빛 의원")))
        }

        @Test
        fun `로그인하면 북마크 여부를 채운다`() {
            entityManager.persist(TestFixtures.companyBookmark(user = entityManager.find(User::class.java, user.id), company = entityManager.find(Company::class.java, quiet.id)))
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(get("/api/v1/companies").header("Authorization", authHeader(user.id!!)))
                .andExpect(jsonPath("$.content[*].isBookmarked").value(contains(false, true)))
        }

        @Test
        fun `페이지를 나눈다`() {
            mockMvc.perform(get("/api/v1/companies").param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.content[*].corpNm").value(contains("새솔요양병원")))
                .andExpect(jsonPath("$.pageInfo.totalPages").value(2))
        }

        @Test
        fun `페이지 크기는 1~50`() {
            mockMvc.perform(get("/api/v1/companies").param("size", "51")).andExpect(status().isBadRequest)
            mockMvc.perform(get("/api/v1/companies").param("size", "0")).andExpect(status().isBadRequest)
        }
    }

    @Nested
    @DisplayName("GET /api/v1/companies/{companyId} - 회사 상세")
    inner class Detail {

        @Test
        fun `진행 중 공고 수와 북마크한 사용자 수, 내 새 공고 알림 구독을 준다`() {
            val me = entityManager.find(User::class.java, user.id)
            val company = entityManager.find(Company::class.java, quiet.id)
            val other = TestFixtures.user(nickname = "다른북마크", providerId = "company-feature-other").also(entityManager::persist)
            entityManager.persist(TestFixtures.companyBookmark(user = me, company = company))
            entityManager.persist(TestFixtures.companyBookmark(user = other, company = company))
            val subscription = Subscription(user = me, type = SubscriptionType.JOB_COMPANY, company = company)
                .also(entityManager::persist)
            entityManager.flush()
            entityManager.clear()

            mockMvc.perform(get("/api/v1/companies/{id}", quiet.id).header("Authorization", authHeader(user.id!!)))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.corpNm").value("새솔요양병원"))
                .andExpect(jsonPath("$.activeJobPostingCount").value(1))
                .andExpect(jsonPath("$.bookmarkCount").value(2))
                .andExpect(jsonPath("$.isBookmarked").value(true))
                .andExpect(jsonPath("$.subscriptionId").value(subscription.id!!.toInt()))
        }

        @Test
        fun `비로그인이면 북마크·구독은 비어 있다`() {
            mockMvc.perform(get("/api/v1/companies/{id}", dormant.id))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.activeJobPostingCount").value(0))
                .andExpect(jsonPath("$.isBookmarked").value(false))
                .andExpect(jsonPath("$.subscriptionId").value(nullValue()))
        }
    }

    @Test
    fun `북마크한 회사 목록은 회사마다 진행 중 공고 수를 준다`() {
        val me = entityManager.find(User::class.java, user.id)
        entityManager.persist(TestFixtures.companyBookmark(user = me, company = entityManager.find(Company::class.java, busy.id)))
        entityManager.flush()
        entityManager.persist(TestFixtures.companyBookmark(user = me, company = entityManager.find(Company::class.java, dormant.id)))
        entityManager.flush()
        entityManager.clear()

        mockMvc.perform(get("/api/v1/companies/bookmarked").header("Authorization", authHeader(user.id!!)))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$").value(hasSize<Any>(2)))
            .andExpect(jsonPath("$[*].corpNm").value(contains("한빛 의원", "한빛대학교병원")))
            .andExpect(jsonPath("$[*].activeJobPostingCount").value(contains(0, 2)))
            .andExpect(jsonPath("$[*].isBookmarked").value(contains(true, true)))
    }

    @Test
    fun `GET job-postings companyId - 회사의 진행 중 공고만, 회사 상세의 공고 수와 같은 기준으로`() {
        mockMvc.perform(get("/api/v1/job-postings").param("companyId", quiet.id.toString()).param("size", "20"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.content[*].wantedTitle").value(contains("외래 간호사")))
    }

    @Test
    fun `채용공고 상세의 회사는 내가 북마크했는지 알려 준다`() {
        val postingId = entityManager.createQuery(
            "SELECT p.id FROM JobPosting p WHERE p.company.id = :companyId AND p.wantedTitle = '병동 간호사'",
            Long::class.javaObjectType,
        ).setParameter("companyId", busy.id).singleResult
        entityManager.persist(TestFixtures.companyBookmark(user = entityManager.find(User::class.java, user.id), company = entityManager.find(Company::class.java, busy.id)))
        entityManager.flush()
        entityManager.clear()

        mockMvc.perform(get("/api/v1/job-postings/{id}", postingId).header("Authorization", authHeader(user.id!!)))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.company.id").value(busy.id!!.toInt()))
            .andExpect(jsonPath("$.company.isBookmarked").value(true))

        mockMvc.perform(get("/api/v1/job-postings/{id}", postingId))
            .andExpect(jsonPath("$.company.isBookmarked").value(false))
    }

    private fun posting(
        company: Company,
        title: String,
        expiresAt: LocalDateTime? = LocalDateTime.now().plusDays(30),
        isActive: Boolean = true,
        jobsCd: String = "304000",
    ): JobPosting = TestFixtures.jobPosting(title = title, expiresAt = expiresAt, isActive = isActive, jobsCd = jobsCd).also {
        it.changeCompany(company)
        entityManager.persist(it)
    }
}
