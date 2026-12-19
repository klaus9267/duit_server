package duit.server.domain.job.controller

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.entity.AddressLocation
import duit.server.domain.job.entity.AddressLocationStatus
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingLocation
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.everyItem
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

/**
 * 근무지 좌표는 기준점(서울시청 위경도를 100m 격자에 맞춘 점)에서 떨어진 거리로 직접 넣는다. 실제 주소 좌표가 아니다.
 *   E: 남쪽 120m (구간 1), C: 동쪽 120m (구간 1, E 보다 먼저 등록), A: 동쪽 250m (구간 2),
 *   B: 북쪽 1,050m (구간 10), D: 동쪽 3,000m (구간 30), F: 좌표 없음
 */
@DisplayName("채용공고 목록 위치 조건")
class JobPostingLocationApiIntegrationTest : IntegrationTestSupport() {

    private val latitude = "37.5665"
    private val longitude = "126.9780"
    private val origin = requireNotNull(
        JobPostingCursorPaginationParam(latitude = 37.5665, longitude = 126.9780).locationQuery()?.origin
    )
    private val ids = mutableMapOf<String, Int>()

    @BeforeEach
    fun setUpPostings() {
        place("C", dx = 120, dy = 0)
        place("A", dx = 250, dy = 0)
        place("B", dx = 0, dy = 1_050)
        place("D", dx = 3_000, dy = 0)
        place("E", dx = 0, dy = -120)
        place("F", dx = null, dy = null)
        entityManager.flush()
        entityManager.clear()
    }

    @Test
    fun `가까운 순으로 정렬하고 같은 100m 구간은 최신 공고가 먼저다 - 커서로 끝까지 넘겨도 빠짐이 없다`() {
        val pages = mutableListOf<JsonNode>()
        var cursor: String? = null
        do {
            val body = list("field" to "DISTANCE", "latitude" to latitude, "longitude" to longitude, "size" to "2", "cursor" to cursor)
            pages.add(body)
            cursor = body["pageInfo"]["nextCursor"]?.takeUnless { it.isNull }?.asText()
        } while (cursor != null)

        val items = pages.flatMap { it["content"].toList() }
        assertEquals(listOf("E", "C", "A", "B", "D").map(ids::getValue), items.map { it["id"].asInt() })
        assertEquals(listOf(0.1, 0.1, 0.2, 1.0, 3.0), items.map { it["distanceKm"].asDouble() })
        assertEquals(3, pages.size)
    }

    @Test
    fun `반경 안의 공고만 조회한다`() {
        request("latitude" to latitude, "longitude" to longitude, "radiusKm" to "1")
            .andExpect(jsonPath("$.content[*].id").value(containsInAnyOrder(ids["E"], ids["C"], ids["A"])))
    }

    @Test
    fun `위치 조건이 없으면 기존처럼 좌표 없는 공고도 나오고 거리는 비어 있다`() {
        request()
            .andExpect(jsonPath("$.content[*].id").value(hasItem(ids["F"])))
            .andExpect(jsonPath("$.content[*].distanceKm").value(everyItem(nullValue())))
    }

    @Test
    fun `응답에 좌표를 담지 않는다`() {
        val body = request("field" to "DISTANCE", "latitude" to latitude, "longitude" to longitude)
            .andReturn().response.contentAsString
        listOf("utmk", "entX", "entY", "latitude", "longitude", "coordinate").forEach {
            assertFalse(body.contains(it, ignoreCase = true)) { "응답에 $it 가 있으면 안 된다" }
        }
    }

    @Test
    fun `잘못된 위치 조건은 400`() {
        mockMvc.perform(get("/api/v1/job-postings").param("latitude", latitude)).andExpect(status().isBadRequest)
        mockMvc.perform(get("/api/v1/job-postings").param("field", "DISTANCE")).andExpect(status().isBadRequest)
        mockMvc.perform(get("/api/v1/job-postings").param("latitude", "40.7").param("longitude", "-74.0"))
            .andExpect(status().isBadRequest)
        mockMvc.perform(get("/api/v1/job-postings").param("radiusKm", "3")).andExpect(status().isBadRequest)
    }

    private fun place(name: String, dx: Int?, dy: Int?) {
        val address = "위치테스트 $name 1"
        val posting: JobPosting = TestFixtures.jobPosting(title = "위치테스트 $name", workRegion = null, location = address)
            .also(entityManager::persist)
        val location = AddressLocation(address = address).apply {
            if (dx != null && dy != null) resolve((origin.x + dx).toInt(), (origin.y + dy).toInt())
        }.also(entityManager::persist)
        require((dx == null) == (location.status == AddressLocationStatus.PENDING))
        entityManager.persist(JobPostingLocation(posting.id!!, location, LocalDateTime.now()))
        ids[name] = posting.id!!.toInt()
    }

    private fun request(vararg params: Pair<String, String?>): ResultActions =
        mockMvc.perform(
            get("/api/v1/job-postings")
                .apply {
                    if (params.none { it.first == "size" }) param("size", "50")
                    params.forEach { (name, value) -> value?.let { param(name, it) } }
                }
        ).andExpect(status().isOk)

    private fun list(vararg params: Pair<String, String?>): JsonNode =
        objectMapper.readTree(request(*params).andReturn().response.contentAsString)
}
