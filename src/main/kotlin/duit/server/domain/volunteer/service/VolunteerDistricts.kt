package duit.server.domain.volunteer.service

import duit.server.domain.job.entity.WorkRegion
import duit.server.domain.volunteer.repository.VolunteerPostingRepository
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.Instant

/**
 * 시군구 참고값. 공고들로부터 배운 값을 한 시간 동안 메모리에 둔다 (수집 중에만 쓴다).
 *  - 좌표가 없는 공고(VMS, 상세를 안 읽은 1365)의 거리순 근삿값: 같은 시군구 공고 좌표의 평균
 *  - 1365 목록의 시군구 코드 → 이름: 상세를 읽은 공고의 주소에서 배운다
 */
@Component
class VolunteerDistricts(
    private val postingRepository: VolunteerPostingRepository,
) {
    @Volatile
    private var snapshot: Snapshot? = null

    fun centroid(region: WorkRegion?, sigungu: String?): Pair<Double, Double>? {
        if (region == null || sigungu == null) return null
        return current().centroids[region to sigungu]
    }

    fun sigunguOf(districtCode: String?): String? = districtCode?.let { current().names[it] }

    fun invalidate() {
        snapshot = null
    }

    private fun current(): Snapshot {
        snapshot?.takeIf { Duration.between(it.loadedAt, Instant.now()) < TTL }?.let { return it }
        val centroids = postingRepository.findDistrictCentroids()
            .associate { (it.region to it.sigungu) to (it.latitude to it.longitude) }
        val names = postingRepository.findDistrictNames()
            .groupBy({ it.districtCode }, { it.sigungu })
            .mapValues { (_, names) -> names.groupingBy { it }.eachCount().maxBy { it.value }.key }
        return Snapshot(centroids, names, Instant.now()).also { snapshot = it }
    }

    private class Snapshot(
        val centroids: Map<Pair<WorkRegion, String>, Pair<Double, Double>>,
        val names: Map<String, String>,
        val loadedAt: Instant,
    )

    companion object {
        private val TTL: Duration = Duration.ofHours(1)
    }
}
