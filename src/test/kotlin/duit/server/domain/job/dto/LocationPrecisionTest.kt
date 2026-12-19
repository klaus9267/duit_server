package duit.server.domain.job.dto

import duit.server.domain.job.service.UtmkPoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("LocationPrecision 100m 단위 처리")
class LocationPrecisionTest {

    @Test
    @DisplayName("기준점을 100m 격자에 맞춘다")
    fun snapsToGrid() {
        assertEquals(UtmkPoint(953_900, 1_952_000), LocationPrecision.snap(UtmkPoint(953_901, 1_952_032)))
        assertEquals(UtmkPoint(954_000, 1_952_100), LocationPrecision.snap(UtmkPoint(953_950, 1_952_050)))
    }

    @Test
    @DisplayName("거리 구간은 100m 단위로 내리고, km 는 구간 아래 끝이다")
    fun bucketsDistance() {
        val origin = UtmkPoint(1_000_000, 2_000_000)
        assertEquals(0, LocationPrecision.bucketOf(LocationPrecision.squaredDistance(origin, 1_000_099, 2_000_000)))
        assertEquals(1, LocationPrecision.bucketOf(LocationPrecision.squaredDistance(origin, 1_000_100, 2_000_000)))
        assertEquals(50, LocationPrecision.bucketOf(LocationPrecision.squaredDistance(origin, 1_003_000, 2_004_000)))
        assertEquals(5.0, LocationPrecision.kilometers(50))
    }

    @Test
    @DisplayName("국토 끝에서 끝까지의 거리도 제곱합이 넘치지 않는다")
    fun noOverflowAcrossCountry() {
        val squared = LocationPrecision.squaredDistance(UtmkPoint(750_000, 1_450_000), 1_390_000, 2_010_000)
        assertEquals(640_000L * 640_000 + 560_000L * 560_000, squared)
    }
}
