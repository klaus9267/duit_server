package duit.server.domain.calendarfeed.controller

import duit.server.application.common.RequireAuth
import duit.server.domain.calendarfeed.dto.CalendarFeedRequest
import duit.server.domain.calendarfeed.dto.CalendarFeedResponse
import duit.server.domain.calendarfeed.service.CalendarFeedService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/calendar-feed")
@Tag(name = "Calendar Feed", description = "다른 캘린더 앱에서 내 근무나 마감을 보는 구독 주소")
class CalendarFeedController(
    private val calendarFeedService: CalendarFeedService,
) {

    @GetMapping
    @Operation(summary = "내 구독 주소", description = "만들지 않았으면 url 이 null 이고, 나머지는 처음 값이다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun getFeed(): CalendarFeedResponse = calendarFeedService.getFeed()

    @PutMapping
    @Operation(
        summary = "구독 주소 만들기·넣을 것 바꾸기",
        description = "'구독 주소 복사' 를 누를 때 부른다. 이미 있으면 주소는 그대로이고, 바꾼 것은 캘린더 앱이 다음에 받아 갈 때 보인다. " +
            "content 가 달라지면 새 주소가 된다",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun openFeed(@RequestBody request: CalendarFeedRequest): CalendarFeedResponse = calendarFeedService.open(request)

    @DeleteMapping
    @Operation(summary = "구독 주소 닫기", description = "캘린더 앱이 더 받아 가지 못한다. 다시 만들면 새 주소가 된다. 이미 닫았어도 204")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun closeFeed() = calendarFeedService.close()

    @GetMapping("/{token}/duit.ics")
    @Operation(
        summary = "캘린더 앱이 받아 가는 일정",
        description = "로그인하지 않아도 된다. 근무는 지난달부터 앞으로 1년, 마감은 북마크한 것의 남은 마감이다. " +
            "iCalendar 글이고, 닫혔거나 없는 주소는 404",
    )
    @ResponseStatus(HttpStatus.OK)
    fun readFeed(@PathVariable token: String): ResponseEntity<String> =
        ResponseEntity.ok().contentType(ICALENDAR).body(calendarFeedService.read(token))

    companion object {
        private val ICALENDAR = MediaType("text", "calendar", Charsets.UTF_8)
    }
}
