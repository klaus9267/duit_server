package duit.server.domain.calendarfeed.repository

import duit.server.domain.calendarfeed.entity.CalendarFeed
import org.springframework.data.jpa.repository.JpaRepository

interface CalendarFeedRepository : JpaRepository<CalendarFeed, Long> {

    fun findByToken(token: String): CalendarFeed?
}
