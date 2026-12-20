package duit.server.domain.event.dto

import duit.server.domain.common.dto.pagination.PaginationField
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("EventCursorPaginationParam 필터와 캐시 키")
class EventCursorPaginationParamTest {

    private val nov1: LocalDate = LocalDate.of(2026, 11, 1)
    private val nov30: LocalDate = LocalDate.of(2026, 11, 30)

    @Test
    @DisplayName("날짜·유형 필터가 없으면 기본 키다")
    fun cacheKeyWithoutFilters() {
        assertEquals("created_at:sg:active:*:10:first", EventCursorPaginationParam().cacheKey())
        assertEquals("start_date:h3:sg:active:*:20:first", EventCursorPaginationParam(field = PaginationField.START_DATE, size = 20, hostId = 3).cacheKey())
    }

    @Test
    @DisplayName("유형 필터는 정렬된 코드로 키에 들어가고, ALL 이라는 유형을 골라도 거르지 않는 요청과 키가 겹치지 않는다")
    fun cacheKeyIncludesTypeCodes() {
        assertEquals(
            "created_at:sg:active:INTERNSHIP,TRAINING:10:first",
            EventCursorPaginationParam().withResolvedTypes(setOf("TRAINING", "INTERNSHIP")).cacheKey(),
        )
        assertEquals("created_at:sg:active::10:first", EventCursorPaginationParam().withResolvedTypes(emptySet()).cacheKey())
        assertNotEquals(EventCursorPaginationParam().cacheKey(), EventCursorPaginationParam().withResolvedTypes(setOf("ALL")).cacheKey())
    }

    @Test
    @DisplayName("날짜 필터는 캐시 키에 들어가고, 범위가 다르면 키도 다르다")
    fun cacheKeyIncludesDateFilters() {
        val eventFiltered = EventCursorPaginationParam(eventDateFrom = nov1, eventDateTo = nov30)
        val recruitmentFiltered = EventCursorPaginationParam(recruitmentDateFrom = nov1)

        assertEquals("created_at:e2026-11-01~2026-11-30:sg:active:*:10:first", eventFiltered.cacheKey())
        assertEquals("created_at:r2026-11-01~:sg:active:*:10:first", recruitmentFiltered.cacheKey())
        assertNotEquals(eventFiltered.cacheKey(), EventCursorPaginationParam(eventDateFrom = nov1).cacheKey())
    }

    @Test
    @DisplayName("범위 시작이 끝보다 늦으면 IllegalArgumentException, 같은 날은 허용")
    fun rejectsReversedRange() {
        assertThrows<IllegalArgumentException> { EventCursorPaginationParam(eventDateFrom = nov30, eventDateTo = nov1) }
        assertThrows<IllegalArgumentException> { EventCursorPaginationParam(recruitmentDateFrom = nov30, recruitmentDateTo = nov1) }
        assertDoesNotThrow { EventCursorPaginationParam(eventDateFrom = nov1, eventDateTo = nov1) }
    }

    @Test
    @DisplayName("범위는 양 끝 날짜를 하루 단위로 포함한다")
    fun rangeBoundsCoverWholeDays() {
        val range = EventCursorPaginationParam(eventDateFrom = nov1, eventDateTo = nov30).eventDateRange()

        assertEquals(LocalDateTime.of(2026, 11, 1, 0, 0), range.startInclusive)
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), range.endExclusive)
    }
}
