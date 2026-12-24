package duit.server.domain.job.controller

import duit.server.domain.job.dto.JobPostingFilterParam
import duit.server.domain.job.entity.AddressLocation
import duit.server.domain.job.entity.CloseType
import duit.server.domain.job.entity.EmploymentType
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingLocation
import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.job.reading.JobTraitReader
import duit.server.domain.location.entity.LocationUsagePurpose
import duit.server.domain.location.repository.LocationUsageLogRepository
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("GET /api/v1/job-postings/count")
class JobPostingCountIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var locationUsageLogRepository: LocationUsageLogRepository

    private lateinit var user: User
    private lateinit var seoul: JobPosting

    private val near = arrayOf("latitude" to "37.5665", "longitude" to "126.9780")

    @BeforeEach
    fun setUpPostings() {
        user = TestFixtures.user(email = "job-count@example.com", nickname = "개수유저", providerId = "job-count")
            .also(entityManager::persist)

        seoul = persist(TestFixtures.jobPosting(title = "서울 정규직", companyName = "개수서울병원"))
        persist(
            TestFixtures.jobPosting(
                title = "서울 계약직", employmentType = EmploymentType.CONTRACT, closeType = CloseType.ON_HIRE, expiresAt = null,
            )
        )
        persist(TestFixtures.jobPosting(title = "부산 정규직", workRegion = WorkRegion.BUSAN))
        persist(TestFixtures.hospitalJobPosting(title = "병원 시간제", employmentTypes = "시간제"))
        persist(TestFixtures.alioJobPosting(serialNumber = 71L))

        // 목록에 나오지 않는 공고: 마감이 지남, 내려감, 간호사 직종이 아님, 다른 출처와 겹침
        persist(TestFixtures.jobPosting(title = "마감 지난 공고", expiresAt = LocalDateTime.now().minusDays(1)))
        persist(TestFixtures.jobPosting(title = "내려간 공고", isActive = false))
        persist(TestFixtures.jobPosting(title = "간호조무사 공고", jobsCd = "307500"))
        val duplicate = persist(TestFixtures.hospitalJobPosting(title = "겹친 공고", duplicateOfId = seoul.id))

        entityManager.persist(TestFixtures.jobBookmark(user, seoul))
        entityManager.persist(TestFixtures.jobBookmark(user, duplicate))
        locate(seoul, dx = 200)
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `조건이 없으면 목록에 나오는 공고 수를 숫자 하나로 준다`() {
        val body = mockMvc.perform(get("/api/v1/job-postings/count"))
            .andExpect(status().isOk).andReturn().response.contentAsString

        assertThat(body).isEqualTo("5")
        assertThat(listedCount()).isEqualTo(5)
    }

    @Test
    fun `어떤 조건이든 목록을 끝까지 넘긴 개수와 같다`() {
        val conditions = listOf(
            arrayOf("workRegions" to "SEOUL"),
            arrayOf("workRegions" to "SEOUL", "workRegions" to "BUSAN"),
            arrayOf("employmentTypes" to "FULL_TIME"),
            arrayOf("employmentTypes" to "PART_TIME", "employmentTypes" to "CONTRACT"),
            arrayOf("educationLevel" to "ASSOCIATE"),
            arrayOf("salaryType" to "ANNUAL"),
            arrayOf("closeTypes" to "ON_HIRE"),
            arrayOf("facilityTypes" to "HOSPITAL"),
            arrayOf("facilityTypes" to "CARE_FACILITY", "facilityTypes" to "OTHER"),
            arrayOf("careers" to "ENTRY"),
            arrayOf("careers" to "GRADUATE", "careers" to "TEN_PLUS"),
            arrayOf("shifts" to "DAY"),
            arrayOf("facilityTypes" to "HOSPITAL", "careers" to "ENTRY", "shifts" to "DAY", "shifts" to "EVENING"),
            arrayOf("searchKeyword" to "개수서울병원"),
            arrayOf("searchKeyword" to "없는 검색어"),
            arrayOf("companyId" to "${seoul.company!!.id}"),
            near,
            arrayOf(*near, "radiusKm" to "1"),
            arrayOf(*near, "radiusKm" to "0.1"),
            arrayOf("bookmarked" to "true"),
        )

        val counts = conditions.map { condition ->
            count(*condition).also {
                assertThat(it).describedAs(condition.joinToString()).isEqualTo(listedCount(*condition))
            }
        }
        // 조건이 실제로 걸러 낸다 (모두 0이거나 모두 전체면 비교에 뜻이 없다)
        assertThat(counts).contains(0, 1, 2, 3)
    }

    @Test
    fun `북마크 조건은 로그인한 사용자의 북마크만 세고, 겹친 공고도 목록처럼 센다`() {
        assertThat(count("bookmarked" to "true", user = user)).isEqualTo(2)
        assertThat(listedCount("bookmarked" to "true", user = user)).isEqualTo(2)
        assertThat(count("bookmarked" to "true", "searchKeyword" to "겹친", user = user)).isEqualTo(1)
    }

    @Test
    fun `로그인한 사용자가 위치 조건으로 세면 목록과 같은 목적으로 이용사실을 남긴다`() {
        count(*near)
        assertThat(locationUsageLogRepository.count()).isZero()

        count(*near, user = user)
        count(user = user)

        assertThat(locationUsageLogRepository.findAll().map { it.purpose }).containsExactly(LocationUsagePurpose.JOB_POSTING_SEARCH)
    }

    @Test
    fun `잘못된 조건은 목록처럼 400`() {
        listOf(
            arrayOf("latitude" to "37.5665"),
            arrayOf("latitude" to "40.7", "longitude" to "-74.0"),
            arrayOf("radiusKm" to "3"),
            arrayOf("workRegions" to "NOWHERE"),
        ).forEach { params ->
            mockMvc.perform(request("/api/v1/job-postings/count", params, user = null)).andExpect(status().isBadRequest)
        }
    }

    private fun persist(posting: JobPosting): JobPosting = posting.also {
        it.changeTraits(JobTraitReader.read(it, LocalDate.now()))
        entityManager.persist(it)
        entityManager.flush()
    }

    // 기준점(서울시청을 100m 격자에 맞춘 점)에서 동쪽으로 [dx]m
    private fun locate(posting: JobPosting, dx: Int) {
        val origin = requireNotNull(JobPostingFilterParam(latitude = 37.5665, longitude = 126.9780).locationQuery()).origin
        val location = AddressLocation(address = "개수테스트 1")
            .apply { resolve((origin.x + dx).toInt(), origin.y.toInt()) }
            .also(entityManager::persist)
        entityManager.persist(JobPostingLocation(posting.id!!, location, LocalDateTime.now()))
    }

    private fun request(path: String, params: Array<out Pair<String, String>>, user: User?): MockHttpServletRequestBuilder =
        get(path).apply {
            params.forEach { (name, value) -> param(name, value) }
            user?.let { header("Authorization", authHeader(it.id!!)) }
        }

    private fun count(vararg params: Pair<String, String>, user: User? = null): Int =
        mockMvc.perform(request("/api/v1/job-postings/count", params, user))
            .andExpect(status().isOk).andReturn().response.contentAsString.toInt()

    /** 목록을 두 건씩 끝까지 넘겨 나온 공고 수 */
    private fun listedCount(vararg params: Pair<String, String>, user: User? = null): Int {
        val ids = mutableListOf<Long>()
        var cursor: String? = null
        do {
            val request = request("/api/v1/job-postings", params, user).param("size", "2")
            cursor?.let { request.param("cursor", it) }
            val body = objectMapper.readTree(mockMvc.perform(request).andExpect(status().isOk).andReturn().response.contentAsString)
            ids += body["content"].map { it["id"].asLong() }
            cursor = body["pageInfo"]["nextCursor"]?.takeUnless { it.isNull }?.asText()
        } while (cursor != null)
        assertThat(ids).doesNotHaveDuplicates()
        return ids.size
    }
}
