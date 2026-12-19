package duit.server.domain.location

import duit.server.domain.location.entity.LocationUsageLog
import duit.server.domain.location.entity.LocationUsagePurpose
import duit.server.domain.location.repository.LocationUsageLogRepository
import duit.server.domain.location.service.LocationUsageService
import duit.server.domain.user.entity.User
import duit.server.domain.user.repository.UserRepository
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

@DisplayName("위치정보 이용사실 확인자료")
class LocationUsageLogIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var locationUsageLogRepository: LocationUsageLogRepository

    @Autowired
    private lateinit var locationUsageService: LocationUsageService

    @Autowired
    private lateinit var userRepository: UserRepository

    private lateinit var user: User

    @BeforeEach
    fun setUpUser() {
        user = TestFixtures.user(email = "location-usage@example.com", nickname = "위치기록", providerId = "location-usage")
            .also(entityManager::persist)
        entityManager.flush()
    }

    @Test
    fun `로그인한 사용자가 위치 조건으로 검색하면 사용자·목적·일시를 남긴다`() {
        val before = LocalDateTime.now().minusSeconds(1)

        mockMvc.perform(
            get("/api/v1/job-postings").header("Authorization", authHeader(user.id!!))
                .param("latitude", "37.5665").param("longitude", "126.9780").param("radiusKm", "3")
        ).andExpect(status().isOk)

        val logs = locationUsageLogRepository.findAll()
        assertEquals(1, logs.size)
        assertEquals(user.id, logs.single().user.id)
        assertEquals(LocationUsagePurpose.JOB_POSTING_SEARCH, logs.single().purpose)
        assertTrue(!logs.single().usedAt.isBefore(before))
    }

    @Test
    fun `로그인하지 않았거나 위치 조건이 없으면 남기지 않는다`() {
        mockMvc.perform(get("/api/v1/job-postings").param("latitude", "37.5665").param("longitude", "126.9780"))
            .andExpect(status().isOk)
        mockMvc.perform(get("/api/v1/job-postings").header("Authorization", authHeader(user.id!!)))
            .andExpect(status().isOk)

        assertEquals(0, locationUsageLogRepository.count())
    }

    @Test
    fun `잘못된 위치 조건(400)은 검색 전에 막혀 남기지 않는다`() {
        mockMvc.perform(
            get("/api/v1/job-postings").header("Authorization", authHeader(user.id!!))
                .param("latitude", "40.7").param("longitude", "-74.0")
        ).andExpect(status().isBadRequest)

        assertEquals(0, locationUsageLogRepository.count())
    }

    @Test
    fun `6개월이 지난 기록만 지운다`() {
        val now = LocalDateTime.of(2026, 12, 19, 4, 30)
        listOf(now.minusMonths(6).minusMinutes(1), now.minusMonths(6).plusMinutes(1), now.minusDays(1)).forEach {
            locationUsageLogRepository.save(LocationUsageLog(user = user, purpose = LocationUsagePurpose.JOB_POSTING_SEARCH, usedAt = it))
        }

        assertEquals(1, locationUsageService.deleteExpired(now))
        assertEquals(2, locationUsageLogRepository.count())
    }

    @Test
    fun `회원을 지우면 기록도 함께 지워진다`() {
        locationUsageLogRepository.save(LocationUsageLog(user = user, purpose = LocationUsagePurpose.JOB_POSTING_SEARCH, usedAt = LocalDateTime.now()))
        entityManager.flush()
        entityManager.clear()

        userRepository.deleteById(user.id!!)
        entityManager.flush()
        entityManager.clear()

        assertEquals(0, locationUsageLogRepository.countByUserId(user.id!!))
    }
}
