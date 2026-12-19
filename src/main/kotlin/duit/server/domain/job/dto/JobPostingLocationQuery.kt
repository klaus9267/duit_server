package duit.server.domain.job.dto

import duit.server.domain.job.service.UtmkPoint
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * 채용공고 위치 조건 (UTM-K, 미터).
 *
 * 좌표 원자료는 국외 반출·인터넷 표시가 금지돼 있어, API 결과로 근무지 좌표를 거꾸로 계산하지 못하게
 * 기준점·거리·반경을 모두 [LocationPrecision.METERS] 단위로 맞춘다.
 *
 * @property origin 거리 기준점 (100m 격자). 거리순 정렬과 반경 필터, 응답의 거리 계산에 쓴다
 * @property radiusMeters 반경 (100m 단위로 올림)
 */
data class JobPostingLocationQuery(
    val origin: UtmkPoint,
    val radiusMeters: Long?,
)

object LocationPrecision {
    const val METERS = 100L

    fun snap(point: UtmkPoint): UtmkPoint =
        UtmkPoint(Math.round(point.x.toDouble() / METERS) * METERS, Math.round(point.y.toDouble() / METERS) * METERS)

    fun squaredDistance(origin: UtmkPoint, x: Int, y: Int): Long {
        val dx = x - origin.x
        val dy = y - origin.y
        return dx * dx + dy * dy
    }

    /**
     * 100m 단위 거리 구간. DB 쿼리(floor(sqrt(정수) / 100))와 같은 계산이다 — 정수 제곱합은 double 로 정확히 표현되고
     * sqrt·나눗셈은 IEEE 754 가 정확한 반올림을 보장하므로 DB 와 애플리케이션 결과가 같다 (커서가 어긋나지 않음)
     */
    fun bucketOf(squaredDistance: Long): Long = floor(sqrt(squaredDistance.toDouble()) / METERS).toLong()

    fun kilometers(bucket: Long): Double = bucket / 10.0
}
