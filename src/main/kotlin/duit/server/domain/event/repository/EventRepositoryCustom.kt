package duit.server.domain.event.repository

import duit.server.domain.event.dto.EventCursorPaginationParam
import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import java.time.LocalDateTime
import java.time.YearMonth

interface EventRepositoryCustom {

    fun findEventsForScheduler(status: EventStatus): List<Event>

    fun findEvents(param: EventCursorPaginationParam, currentUserId: Long?): List<Event>

    /** 행사 기간이나 모집 기간이 [month] 에 걸치는 승인된 행사 (주최·조회수 포함) */
    fun findCalendarEvents(month: YearMonth): List<Event>

    fun findEventsWithIncorrectStatus(now: LocalDateTime): List<Event>
}
