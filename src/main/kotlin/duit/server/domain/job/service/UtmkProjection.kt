package duit.server.domain.job.service

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * WGS84 위경도 → UTM-K(EPSG:5179) 투영. 주소 좌표 API 가 UTM-K 로 주므로 클라이언트 위치를 같은 좌표계로 바꾼다.
 * GRS80 타원체, 원점 38°N 127.5°E, 축척 0.9996, 가산값 (1,000,000, 2,000,000). 미터 단위 정수로 반올림한다.
 */
object UtmkProjection {
    private const val SEMI_MAJOR_AXIS = 6378137.0
    private const val FLATTENING = 1 / 298.257222101
    private const val SCALE = 0.9996
    private const val ORIGIN_LATITUDE = 38.0
    private const val ORIGIN_LONGITUDE = 127.5
    private const val FALSE_EASTING = 1_000_000.0
    private const val FALSE_NORTHING = 2_000_000.0

    private const val E2 = FLATTENING * (2 - FLATTENING)
    private const val E4 = E2 * E2
    private const val E6 = E4 * E2
    private const val EP2 = E2 / (1 - E2)
    private val ORIGIN_ARC = meridianArc(Math.toRadians(ORIGIN_LATITUDE))

    fun fromWgs84(latitude: Double, longitude: Double): UtmkPoint {
        val phi = Math.toRadians(latitude)
        val sinPhi = sin(phi)
        val cosPhi = cos(phi)
        val tanPhi = tan(phi)
        val n = SEMI_MAJOR_AXIS / sqrt(1 - E2 * sinPhi * sinPhi)
        val t = tanPhi * tanPhi
        val c = EP2 * cosPhi * cosPhi
        val a = Math.toRadians(longitude - ORIGIN_LONGITUDE) * cosPhi

        val x = FALSE_EASTING + SCALE * n * (
            a + (1 - t + c) * a.pow(3) / 6 +
                (5 - 18 * t + t * t + 72 * c - 58 * EP2) * a.pow(5) / 120
            )
        val y = FALSE_NORTHING + SCALE * (
            meridianArc(phi) - ORIGIN_ARC + n * tanPhi * (
                a * a / 2 +
                    (5 - t + 9 * c + 4 * c * c) * a.pow(4) / 24 +
                    (61 - 58 * t + t * t + 600 * c - 330 * EP2) * a.pow(6) / 720
                )
            )
        return UtmkPoint(x.roundToLong(), y.roundToLong())
    }

    private fun meridianArc(phi: Double): Double = SEMI_MAJOR_AXIS * (
        (1 - E2 / 4 - 3 * E4 / 64 - 5 * E6 / 256) * phi -
            (3 * E2 / 8 + 3 * E4 / 32 + 45 * E6 / 1024) * sin(2 * phi) +
            (15 * E4 / 256 + 45 * E6 / 1024) * sin(4 * phi) -
            (35 * E6 / 3072) * sin(6 * phi)
        )
}

/** UTM-K 좌표 (미터). 서버 안에서만 쓴다 — 좌표 원자료와 섞이므로 응답·로그로 내보내지 않는다 */
data class UtmkPoint(val x: Long, val y: Long) {
    override fun toString(): String = "UtmkPoint(***)"
}
