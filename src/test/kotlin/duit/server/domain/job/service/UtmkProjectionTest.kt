package duit.server.domain.job.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.math.abs

@DisplayName("UtmkProjection WGS84 → UTM-K(EPSG:5179)")
class UtmkProjectionTest {

    @Test
    @DisplayName("투영 원점은 가산값과 같다")
    fun origin() {
        assertEquals(UtmkPoint(1_000_000, 2_000_000), UtmkProjection.fromWgs84(38.0, 127.5))
    }

    /** 기대값은 PROJ(pyproj, EPSG:4326 → EPSG:5179)로 계산한 값. 반올림 차이를 빼면 1m 안에서 같아야 한다 */
    @ParameterizedTest(name = "{0}")
    @CsvSource(
        "서울시청, 37.5665, 126.9780, 953901.165, 1952032.081",
        "부산시청, 35.1796, 129.0756, 1143467.380, 1688281.982",
        "제주시청, 33.4996, 126.5312, 910010.546, 1501279.789",
        "독도, 37.2426, 131.8644, 1387190.855, 1924904.805",
        "백령도, 37.9667, 124.6667, 751106.499, 2000092.978",
        "마라도, 33.1150, 126.2670, 884964.326, 1458897.241",
    )
    fun matchesProj(name: String, latitude: Double, longitude: Double, expectedX: Double, expectedY: Double) {
        val point = UtmkProjection.fromWgs84(latitude, longitude)

        assertTrue(abs(point.x - expectedX) <= 1.0) { "$name x: ${point.x} vs $expectedX" }
        assertTrue(abs(point.y - expectedY) <= 1.0) { "$name y: ${point.y} vs $expectedY" }
    }

    @Test
    @DisplayName("toString 에 좌표를 드러내지 않는다")
    fun hidesCoordinatesInToString() {
        assertEquals("UtmkPoint(***)", UtmkProjection.fromWgs84(37.5665, 126.9780).toString())
    }
}
