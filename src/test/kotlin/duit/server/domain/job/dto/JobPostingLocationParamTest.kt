package duit.server.domain.job.dto

import duit.server.domain.job.service.UtmkProjection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("채용공고 목록 위치 파라미터")
class JobPostingLocationParamTest {

    @Test
    @DisplayName("위치 파라미터가 없으면 위치 조건도 없다 (기존 동작 그대로)")
    fun noLocationByDefault() {
        assertNull(JobPostingCursorPaginationParam().locationQuery())
    }

    @Test
    @DisplayName("기준점은 100m 격자로, 반경은 100m 단위로 올린다")
    fun originAndRadiusAreQuantized() {
        val query = JobPostingCursorPaginationParam(latitude = 37.5665, longitude = 126.9780, radiusKm = 1.23).locationQuery()!!

        val origin = query.origin
        assertEquals(0, origin.x % 100)
        assertEquals(0, origin.y % 100)
        val exact = UtmkProjection.fromWgs84(37.5665, 126.9780)
        assertTrue(kotlin.math.abs(origin.x - exact.x) <= 50 && kotlin.math.abs(origin.y - exact.y) <= 50)
        assertEquals(1_300, query.radiusMeters)
    }

    @Test
    @DisplayName("잘못된 위치 조합은 IllegalArgumentException")
    fun rejectsInvalidCombinations() {
        assertThrows<IllegalArgumentException> { JobPostingCursorPaginationParam(latitude = 37.5) }
        assertThrows<IllegalArgumentException> { JobPostingCursorPaginationParam(latitude = 40.7, longitude = -74.0) }
        assertThrows<IllegalArgumentException> { JobPostingCursorPaginationParam(radiusKm = 3.0) }
        assertThrows<IllegalArgumentException> { JobPostingCursorPaginationParam(latitude = 37.5, longitude = 127.0, radiusKm = 0.0) }
        assertThrows<IllegalArgumentException> { JobPostingCursorPaginationParam(latitude = 37.5, longitude = 127.0, radiusKm = 101.0) }
        assertThrows<IllegalArgumentException> { JobPostingCursorPaginationParam(field = JobPostingSortField.DISTANCE) }
    }

    @Test
    @DisplayName("거리순 정렬은 기준점만 있으면 되고, 반경 없이도 쓸 수 있다")
    fun distanceSortNeedsOrigin() {
        val query = JobPostingCursorPaginationParam(field = JobPostingSortField.DISTANCE, latitude = 35.1796, longitude = 129.0756).locationQuery()
        assertNotNull(query)
        assertNull(query!!.radiusMeters)
    }
}
