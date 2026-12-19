package duit.server.domain.job.service

import duit.server.domain.job.entity.AddressLocation
import duit.server.domain.job.entity.JobPostingLocation
import duit.server.domain.job.repository.AddressLocationRepository
import duit.server.domain.job.repository.JobPostingLocationRepository
import duit.server.infrastructure.external.juso.GeocodeResult
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 공고 근무지 → 주소 매핑과 주소별 좌표 상태를 관리한다. 외부 API 호출은 하지 않는다 —
 * 호출은 [duit.server.application.scheduler.JobPostingLocationScheduler] 가 트랜잭션 밖에서 하고 결과만 여기서 짧게 저장한다.
 */
@Service
@Transactional(readOnly = true)
class JobPostingLocationService(
    private val jobPostingLocationRepository: JobPostingLocationRepository,
    private val addressLocationRepository: AddressLocationRepository,
) {
    /** 새 공고나 내용이 바뀐 공고를 정규화한 주소에 연결한다. 연결한 공고 수를 돌려준다 */
    @Transactional
    fun syncMappings(now: LocalDateTime, limit: Int = MAPPING_BATCH): Int {
        val sources = jobPostingLocationRepository.findPostingsNeedingMapping(PageRequest.of(0, limit))
        if (sources.isEmpty()) return 0

        // 정리할 수 없는 원문도 그대로 주소로 남겨 NOT_FOUND 로 끝나게 한다 (매 실행 다시 집히지 않게)
        val addressByPosting = sources.associate { source ->
            source.jobPostingId to (WorkAddressNormalizer.normalize(source.workRegion)
                ?: source.workRegion.trim().take(WorkAddressNormalizer.MAX_LENGTH))
        }
        val existing = addressLocationRepository.findAllByAddressIn(addressByPosting.values.toSet()).associateBy { it.address }
        val created = addressLocationRepository.saveAll(
            (addressByPosting.values.toSet() - existing.keys).map { AddressLocation(address = it) }
        ).associateBy { it.address }
        val locations = existing + created

        val mappings = jobPostingLocationRepository.findAllById(addressByPosting.keys).associateBy { it.jobPostingId }
        addressByPosting.forEach { (jobPostingId, address) ->
            val location = locations.getValue(address)
            mappings[jobPostingId]?.remap(location, now)
                ?: jobPostingLocationRepository.save(JobPostingLocation(jobPostingId, location, now))
        }
        return sources.size
    }

    fun findDueAddresses(now: LocalDateTime, limit: Int = GEOCODE_BATCH): List<AddressToGeocode> =
        addressLocationRepository.findDueForGeocoding(now, PageRequest.of(0, limit))
            .map { AddressToGeocode(it.id!!, it.address) }

    @Transactional
    fun applyResult(addressLocationId: Long, result: GeocodeResult, now: LocalDateTime) {
        val location = addressLocationRepository.findById(addressLocationId).orElse(null) ?: return
        when (result) {
            is GeocodeResult.Found -> location.resolve(result.utmkX, result.utmkY)
            GeocodeResult.NotFound -> location.markNotFound(now)
            is GeocodeResult.Failed -> location.markFailed(now)
        }
    }

    data class AddressToGeocode(val id: Long, val address: String)

    companion object {
        const val MAPPING_BATCH = 500
        const val GEOCODE_BATCH = 50
    }
}
