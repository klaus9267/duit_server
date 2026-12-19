package duit.server.application.scheduler

import duit.server.domain.job.service.JobPostingLocationService
import duit.server.domain.job.service.JobPostingLocationService.AddressToGeocode
import duit.server.infrastructure.external.juso.GeocodeResult
import duit.server.infrastructure.external.juso.JusoGeocoder
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.dao.DataIntegrityViolationException

@DisplayName("JobPostingLocationScheduler 좌표 채우기")
class JobPostingLocationSchedulerTest {

    private lateinit var service: JobPostingLocationService
    private lateinit var geocoder: JusoGeocoder
    private lateinit var scheduler: JobPostingLocationScheduler
    private val sleeps = mutableListOf<Long>()

    private val addresses = (1L..5L).map { AddressToGeocode(it, "주소 $it") }

    @BeforeEach
    fun setUp() {
        service = mockk()
        geocoder = mockk()
        scheduler = JobPostingLocationScheduler(service, geocoder)
        every { service.syncMappings(any(), any()) } returns 0
        every { service.findDueAddresses(any(), any()) } returns addresses
        justRun { service.applyResult(any(), any(), any()) }
        every { geocoder.enabled } returns true
    }

    @Test
    @DisplayName("키가 없으면 아무것도 하지 않는다")
    fun skipsWhenDisabled() {
        every { geocoder.enabled } returns false

        scheduler.resolveLocations()

        verify(exactly = 0) { service.syncMappings(any(), any()) }
    }

    @Test
    @DisplayName("다른 인스턴스와 매핑이 겹쳐 유니크 제약에 걸려도 예외를 밖으로 던지지 않는다")
    fun swallowsConcurrentMappingConflict() {
        every { service.syncMappings(any(), any()) } throws DataIntegrityViolationException("duplicate")

        assertDoesNotThrow { scheduler.resolveLocations() }

        verify(exactly = 0) { service.findDueAddresses(any(), any()) }
    }

    @Test
    @DisplayName("주소마다 결과를 저장하고 호출 사이를 띄운다")
    fun appliesEachResult() {
        every { geocoder.geocode(any()) } returnsMany listOf(
            GeocodeResult.Found(1, 2), GeocodeResult.NotFound, GeocodeResult.Failed("E0007", false),
            GeocodeResult.Found(3, 4), GeocodeResult.NotFound,
        )

        scheduler.process { sleeps += it }

        verify(exactly = 5) { service.applyResult(any(), any(), any()) }
        assertEquals(List(5) { JobPostingLocationScheduler.CALL_INTERVAL_MS }, sleeps)
    }

    @Test
    @DisplayName("키 오류면 그 주소부터 저장하지 않고 멈춘다")
    fun stopsOnConfigError() {
        every { geocoder.geocode(any()) } returnsMany listOf(GeocodeResult.Found(1, 2), GeocodeResult.Failed("E0001", true))

        scheduler.process { sleeps += it }

        verify(exactly = 1) { service.applyResult(1L, any(), any()) }
        verify(exactly = 0) { service.applyResult(2L, any(), any()) }
        verify(exactly = 2) { geocoder.geocode(any()) }
    }

    @Test
    @DisplayName("일시 오류가 연속 3번이면 이번 실행을 멈춘다")
    fun stopsAfterConsecutiveFailures() {
        every { geocoder.geocode(any()) } returns GeocodeResult.Failed("E0007", false)

        scheduler.process { sleeps += it }

        verify(exactly = 3) { service.applyResult(any(), any(), any()) }
        verify(exactly = 3) { geocoder.geocode(any()) }
    }
}
