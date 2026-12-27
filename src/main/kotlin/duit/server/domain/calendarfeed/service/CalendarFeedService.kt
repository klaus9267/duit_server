package duit.server.domain.calendarfeed.service

import duit.server.application.security.SecurityUtil
import duit.server.domain.calendarfeed.dto.CalendarFeedRequest
import duit.server.domain.calendarfeed.dto.CalendarFeedResponse
import duit.server.domain.calendarfeed.entity.CalendarFeed
import duit.server.domain.calendarfeed.repository.CalendarFeedRepository
import duit.server.domain.common.link.RandomTokens
import duit.server.domain.profile.service.PeopleTransaction
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

/**
 * 폰 캘린더를 보지 않는 앱이나 컴퓨터에서 내 일정을 보는 구독 주소.
 *
 * 폰 캘린더에는 앱이 바로 넣는다. 구독 주소는 캘린더 앱이 가끔 받아 가므로 하루쯤 늦게 바뀐다
 */
@Service
@Transactional(readOnly = true)
class CalendarFeedService(
    private val calendarFeedRepository: CalendarFeedRepository,
    private val calendarFeedReader: CalendarFeedReader,
    private val userRepository: UserRepository,
    private val peopleTransaction: PeopleTransaction,
    private val securityUtil: SecurityUtil,
    @Value("\${file.base-url}") private val apiBaseUrl: String,
) {

    fun getFeed(): CalendarFeedResponse =
        calendarFeedRepository.findByIdOrNull(securityUtil.getCurrentUserId())?.let(::responseOf) ?: CalendarFeedResponse.CLOSED

    /** 주소를 만든다. 이미 있으면 주소는 그대로 두고 적는 법만 바꾼다. 근무에서 마감으로 바꾸는 것처럼 넣을 것이 달라지면 새 주소가 된다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun open(request: CalendarFeedRequest): CalendarFeedResponse {
        val userId = securityUtil.getCurrentUserId()
        return peopleTransaction.run(listOf(userId)) {
            val feed = calendarFeedRepository.findByIdOrNull(userId)
                ?.apply {
                    changeContent(request.content, newToken = RandomTokens.next())
                    nameStyle = request.nameStyle
                    includesDaysOff = request.includesDaysOff
                    timed = request.timed
                }
                ?: calendarFeedRepository.save(
                    CalendarFeed(
                        user = userRepository.getReferenceById(userId),
                        token = RandomTokens.next(),
                        content = request.content,
                        nameStyle = request.nameStyle,
                        includesDaysOff = request.includesDaysOff,
                        timed = request.timed,
                    )
                )
            responseOf(feed)
        }
    }

    /** 이미 닫았으면 그대로 끝낸다 */
    @Transactional(propagation = Propagation.SUPPORTS)
    fun close() {
        val userId = securityUtil.getCurrentUserId()
        peopleTransaction.run(listOf(userId)) { calendarFeedRepository.deleteById(userId) }
    }

    /** 캘린더 앱이 [token] 주소에서 받아 가는 글. 로그인하지 않아도 된다 */
    fun read(token: String, today: LocalDate = LocalDate.now()): String {
        val feed = calendarFeedRepository.findByToken(token) ?: throw EntityNotFoundException("닫혔거나 없는 주소입니다")
        return ICalendarWriter.write(calendarFeedReader.read(feed, today))
    }

    private fun responseOf(feed: CalendarFeed) =
        CalendarFeedResponse.from(feed, url = "$apiBaseUrl/api/v1/calendar-feed/${feed.token}/duit.ics")
}
