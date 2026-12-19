package duit.server.domain.job.service

import duit.server.domain.job.entity.AddressLocation
import duit.server.domain.job.entity.AddressLocationStatus
import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.JobPostingLocation
import duit.server.domain.job.entity.JobPostingWork24Detail
import duit.server.domain.job.repository.AddressLocationRepository
import duit.server.domain.job.repository.JobPostingLocationRepository
import duit.server.infrastructure.external.juso.GeocodeResult
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@DisplayName("JobPostingLocationService 공고 위치 매핑과 좌표 상태")
class JobPostingLocationServiceIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var service: JobPostingLocationService

    @Autowired
    private lateinit var addressLocationRepository: AddressLocationRepository

    @Autowired
    private lateinit var jobPostingLocationRepository: JobPostingLocationRepository

    private fun posting(workRegion: String, active: Boolean = true): JobPosting =
        TestFixtures.jobPosting(workRegion = null, location = workRegion, isActive = active).also(entityManager::persist)

    @Test
    fun `활성 공고를 정규화한 주소에 연결하고, 같은 주소는 한 행만 만든다`() {
        val first = posting("(04524)  서울특별시 중구 세종대로 110, 1층 (태평로1가)")
        val second = posting("(04524)  서울특별시 중구 세종대로 110, 3층")
        val third = posting("(48058)  부산광역시 해운대구 센텀중앙로 79")
        posting("(04524)  서울특별시 중구 세종대로 110", active = false)
        entityManager.flush()

        assertEquals(3, service.syncMappings(LocalDateTime.now()))
        entityManager.flush()
        entityManager.clear()

        assertEquals(
            listOf("부산광역시 해운대구 센텀중앙로 79", "서울특별시 중구 세종대로 110"),
            addressLocationRepository.findAll().map { it.address }.sorted(),
        )
        val mappings = jobPostingLocationRepository.findAllById(listOf(first.id!!, second.id!!, third.id!!)).associateBy { it.jobPostingId }
        assertEquals(mappings.getValue(first.id!!).addressLocation.id, mappings.getValue(second.id!!).addressLocation.id)
        assertEquals("부산광역시 해운대구 센텀중앙로 79", mappings.getValue(third.id!!).addressLocation.address)
        assertEquals(0, service.syncMappings(LocalDateTime.now()), "바뀐 공고가 없으면 다시 연결하지 않는다")
    }

    @Test
    fun `공고 근무지가 바뀌면 새 주소로 다시 연결한다`() {
        val posting = posting("(04524)  서울특별시 중구 세종대로 110")
        entityManager.flush()
        service.syncMappings(LocalDateTime.now())
        entityManager.flush()

        Thread.sleep(5)
        posting.updateWork24Detail(JobPostingWork24Detail(workRegion = "(48058)  부산광역시 해운대구 센텀중앙로 79", jobsCd = "304000"))
        entityManager.flush()

        assertEquals(1, service.syncMappings(LocalDateTime.now()))
        entityManager.flush()
        entityManager.clear()
        assertEquals("부산광역시 해운대구 센텀중앙로 79", jobPostingLocationRepository.findById(posting.id!!).get().addressLocation.address)
    }

    @Test
    fun `결과에 따라 상태와 다음 시도 시각을 정한다`() {
        val now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)
        val found = AddressLocation(address = "찾은 주소 1").also(entityManager::persist)
        val missing = AddressLocation(address = "없는 주소 2").also(entityManager::persist)
        val flaky = AddressLocation(address = "일시 오류 주소 3").also(entityManager::persist)

        service.applyResult(found.id!!, GeocodeResult.Found(953_901, 1_952_032), now)
        service.applyResult(missing.id!!, GeocodeResult.NotFound, now)
        service.applyResult(flaky.id!!, GeocodeResult.Failed("E0007", configError = false), now)
        service.applyResult(flaky.id!!, GeocodeResult.Failed("E0007", configError = false), now)
        entityManager.flush()
        entityManager.clear()

        val resolved = addressLocationRepository.findById(found.id!!).get()
        assertEquals(AddressLocationStatus.RESOLVED, resolved.status)
        assertEquals(953_901 to 1_952_032, resolved.utmkX to resolved.utmkY)
        assertNull(resolved.nextAttemptAt)

        val notFound = addressLocationRepository.findById(missing.id!!).get()
        assertEquals(AddressLocationStatus.NOT_FOUND, notFound.status)
        assertEquals(now.plusDays(7), notFound.nextAttemptAt)

        val failed = addressLocationRepository.findById(flaky.id!!).get()
        assertEquals(AddressLocationStatus.FAILED, failed.status)
        assertEquals(2, failed.attempts)
        assertEquals(now.plusMinutes(10), failed.nextAttemptAt, "5분부터 두 배씩 늘린다")
    }

    @Test
    fun `좌표를 찾을 차례인 주소는 활성 공고가 쓰고, 완료되지 않았고, 다시 시도할 시각이 지난 것만이다`() {
        val now = LocalDateTime.now()
        val due = location("대기 주소 1", posting("대기 공고"))
        location("완료 주소 2", posting("완료 공고")) { it.resolve(1, 2) }
        location("나중 주소 3", posting("나중 공고")) { it.markFailed(now) }
        location("마감 공고 주소 4", posting("마감 공고", active = false))
        entityManager.flush()

        assertEquals(listOf(due.id), service.findDueAddresses(now).map { it.id })
    }

    private fun location(address: String, posting: JobPosting, change: (AddressLocation) -> Unit = {}): AddressLocation {
        val location = AddressLocation(address = address).apply(change).also(entityManager::persist)
        entityManager.persist(JobPostingLocation(posting.id!!, location, LocalDateTime.now()))
        return location
    }
}
