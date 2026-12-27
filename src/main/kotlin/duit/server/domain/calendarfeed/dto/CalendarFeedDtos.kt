package duit.server.domain.calendarfeed.dto

import duit.server.domain.calendarfeed.entity.CalendarFeed
import duit.server.domain.calendarfeed.entity.CalendarFeedContent
import duit.server.domain.calendarfeed.entity.DutyNameStyle
import io.swagger.v3.oas.annotations.media.Schema

private const val CONTENT_DESCRIPTION = "주소에 들어가는 것. DUTY = 내 근무, DEADLINE = 북마크한 것의 마감"
private const val NAME_STYLE_DESCRIPTION = "근무를 적는 법. NAME = 나이트, LETTER = N, HOURS = 23–07"
private const val DAYS_OFF_DESCRIPTION = "쉬는 날도 넣기"
private const val TIMED_DESCRIPTION = "시간에 맞춰 넣기. false 면 하루 종일 일정이다"

@Schema(description = "구독 주소에 넣을 것")
data class CalendarFeedRequest(
    @field:Schema(description = "$CONTENT_DESCRIPTION. 있던 주소와 다르면 새 주소로 바뀌고 앞의 주소는 닫힌다")
    val content: CalendarFeedContent,

    @field:Schema(description = NAME_STYLE_DESCRIPTION)
    val nameStyle: DutyNameStyle,

    @field:Schema(description = DAYS_OFF_DESCRIPTION)
    val includesDaysOff: Boolean,

    @field:Schema(description = TIMED_DESCRIPTION)
    val timed: Boolean,
)

@Schema(description = "내 구독 주소")
data class CalendarFeedResponse(
    @field:Schema(
        description = "캘린더 앱에 넣을 주소. 만들지 않았으면 null",
        example = "https://api.dutyit.net/api/v1/calendar-feed/3q2-7wAbCdEfGhIjKlMnOp/duit.ics",
        nullable = true,
    )
    val url: String?,

    @field:Schema(description = "$CONTENT_DESCRIPTION. 만들지 않았으면 null", nullable = true)
    val content: CalendarFeedContent?,

    @field:Schema(description = NAME_STYLE_DESCRIPTION)
    val nameStyle: DutyNameStyle,

    @field:Schema(description = DAYS_OFF_DESCRIPTION)
    val includesDaysOff: Boolean,

    @field:Schema(description = TIMED_DESCRIPTION)
    val timed: Boolean,
) {
    companion object {
        /** 처음 만드는 주소의 값이기도 하다 */
        val CLOSED = CalendarFeedResponse(url = null, content = null, nameStyle = DutyNameStyle.NAME, includesDaysOff = true, timed = false)

        fun from(feed: CalendarFeed, url: String) =
            CalendarFeedResponse(url, feed.content, feed.nameStyle, feed.includesDaysOff, feed.timed)
    }
}
