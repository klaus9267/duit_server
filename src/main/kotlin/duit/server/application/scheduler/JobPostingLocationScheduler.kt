package duit.server.application.scheduler

import duit.server.domain.job.service.JobPostingLocationService
import duit.server.infrastructure.external.juso.GeocodeResult
import duit.server.infrastructure.external.juso.JusoGeocoder
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * 활성 공고 근무지의 좌표를 채운다. 5분마다 새·변경 공고를 주소에 연결하고, 좌표가 없는 주소를 [JobPostingLocationService.GEOCODE_BATCH] 개씩 찾는다.
 * 좌표 API 는 짧은 시간에 몰리면 거절(E0007)하므로 호출 사이를 띄우고, 연속으로 실패하면 이번 실행을 멈춘다.
 * 좌표 값은 로그에 남기지 않는다 (국외 반출·표시 금지 자료).
 */
@Component
@EnableScheduling
@Profile("prod")
class JobPostingLocationScheduler(
    private val locationService: JobPostingLocationService,
    private val geocoder: JusoGeocoder,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT5M")
    fun resolveLocations() {
        if (!geocoder.enabled) return
        try {
            process()
        } catch (e: DataIntegrityViolationException) {
            // blue/green 전환 중에는 두 인스턴스가 함께 돌아 같은 주소·공고를 동시에 넣다 유니크 제약에 걸릴 수 있다. 다음 실행에서 다시 맞춘다
            logger.warn("공고 위치 매핑이 다른 인스턴스와 겹쳐 이번 실행을 건너뜁니다")
        } catch (e: Exception) {
            logger.error("공고 위치 좌표 처리 중 오류", e)
        }
    }

    internal fun process(sleep: (Long) -> Unit = Thread::sleep) {
        val mapped = locationService.syncMappings(LocalDateTime.now())
        val due = locationService.findDueAddresses(LocalDateTime.now())
        if (mapped == 0 && due.isEmpty()) return

        val counts = mutableMapOf("성공" to 0, "주소 없음" to 0, "실패" to 0)
        var consecutiveFailures = 0
        for (address in due) {
            val result = geocoder.geocode(address.address)
            if (result is GeocodeResult.Failed && result.configError) {
                logger.error("주소 API 키 오류로 좌표 처리를 멈춥니다: {}", result.reason)
                break
            }
            locationService.applyResult(address.id, result, LocalDateTime.now())
            when (result) {
                is GeocodeResult.Found -> counts.merge("성공", 1, Int::plus)
                GeocodeResult.NotFound -> counts.merge("주소 없음", 1, Int::plus)
                is GeocodeResult.Failed -> counts.merge("실패", 1, Int::plus).also { logger.warn("좌표 조회 실패: {}", result.reason) }
            }
            consecutiveFailures = if (result is GeocodeResult.Failed) consecutiveFailures + 1 else 0
            if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) break
            sleep(CALL_INTERVAL_MS)
        }
        logger.info("공고 위치 - 새로 연결한 공고 {}건, 좌표 대상 주소 {}건, 결과 {}", mapped, due.size, counts)
    }

    companion object {
        const val CALL_INTERVAL_MS = 300L
        const val MAX_CONSECUTIVE_FAILURES = 3
    }
}
