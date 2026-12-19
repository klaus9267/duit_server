package duit.server.domain.job.repository

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.job.dto.JobPostingCursorPaginationParam
import duit.server.domain.job.dto.LocationPrecision
import duit.server.domain.job.entity.AddressLocation
import duit.server.domain.job.entity.JobPostingLocation
import duit.server.support.IntegrationTestSupport
import duit.server.support.RequiresDocker
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.containers.MySQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.LocalDateTime
import kotlin.random.Random

/**
 * 거리순 커서는 DB 의 floor(sqrt(정수) / 100) 과 애플리케이션의 같은 계산이 일치해야 어긋나지 않는다.
 * H2 는 Java 의 Math.sqrt 라 같을 수밖에 없으니, 실제 MySQL 에서 구간 경계 값까지 확인한다.
 */
@RequiresDocker
@Testcontainers
@DisplayName("채용공고 위치 조건 (MySQL)")
class JobPostingLocationMySqlTest : IntegrationTestSupport() {

    @Test
    fun `MySQL 의 거리 구간 계산이 애플리케이션과 구간 경계까지 같다`() {
        val squaredDistances = (1L..2_000L).flatMap { k -> listOf(k * k * 10_000 - 1, k * k * 10_000, k * k * 10_000 + 1) } +
            List(3_000) { Random(it).nextLong(0, 1_300_000L * 1_300_000L) }
        val values = squaredDistances.joinToString(",") { "ROW($it)" }

        @Suppress("UNCHECKED_CAST")
        // 운영 쿼리처럼 100 을 바인딩 파라미터(double)로 넘긴다
        val rows = entityManager.createNativeQuery(
            "SELECT t.column_0, FLOOR(SQRT(t.column_0) / :meters) FROM (VALUES $values) AS t"
        ).setParameter("meters", LocationPrecision.METERS.toDouble()).resultList as List<Array<Any>>

        val mismatches = rows.filter { (squared, bucket) ->
            (bucket as Number).toLong() != LocationPrecision.bucketOf((squared as Number).toLong())
        }
        assertEquals(squaredDistances.size, rows.size)
        assertEquals(emptyList<Array<Any>>(), mismatches)
    }

    @Test
    fun `MySQL 에서도 가까운 순 정렬·커서·반경이 동작한다`() {
        val origin = requireNotNull(JobPostingCursorPaginationParam(latitude = 37.5665, longitude = 126.9780).locationQuery()?.origin)
        val ids = linkedMapOf<String, Long>()
        listOf("C" to (120 to 0), "A" to (250 to 0), "B" to (0 to 1_050), "D" to (3_000 to 0), "E" to (0 to -120)).forEach { (name, offset) ->
            val address = "MySQL 위치테스트 $name 1"
            val posting = TestFixtures.jobPosting(title = address, workRegion = null, location = address).also(entityManager::persist)
            val location = AddressLocation(address = address)
                .apply { resolve((origin.x + offset.first).toInt(), (origin.y + offset.second).toInt()) }
                .also(entityManager::persist)
            entityManager.persist(JobPostingLocation(posting.id!!, location, LocalDateTime.now()))
            ids[name] = posting.id!!
        }
        entityManager.flush()
        entityManager.clear()

        val pageIds = mutableListOf<Long>()
        var cursor: String? = null
        do {
            val body = list("field" to "DISTANCE", "latitude" to "37.5665", "longitude" to "126.9780", "size" to "2", "cursor" to cursor)
            pageIds += body["content"].map { it["id"].asLong() }
            cursor = body["pageInfo"]["nextCursor"]?.takeUnless { it.isNull }?.asText()
        } while (cursor != null)
        assertEquals(listOf("E", "C", "A", "B", "D").map(ids::getValue), pageIds)

        assertEquals(
            setOf("E", "C", "A").map(ids::getValue).toSet(),
            list("latitude" to "37.5665", "longitude" to "126.9780", "radiusKm" to "1")["content"].map { it["id"].asLong() }.toSet(),
        )
    }

    private fun list(vararg params: Pair<String, String?>): JsonNode {
        val response = mockMvc.perform(
            get("/api/v1/job-postings").apply {
                if (params.none { it.first == "size" }) param("size", "50")
                params.forEach { (name, value) -> value?.let { param(name, it) } }
            }
        ).andExpect(status().isOk).andReturn().response.contentAsString
        return objectMapper.readTree(response)
    }

    companion object {
        @Container
        @JvmStatic
        val mysql = MySQLContainer("mysql:8.0")

        @DynamicPropertySource
        @JvmStatic
        fun mysqlProperties(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url", mysql::getJdbcUrl)
            registry.add("spring.datasource.username", mysql::getUsername)
            registry.add("spring.datasource.password", mysql::getPassword)
            registry.add("spring.datasource.driver-class-name") { mysql.driverClassName }
            registry.add("spring.jpa.properties.hibernate.dialect") { "org.hibernate.dialect.MySQLDialect" }
        }
    }
}
