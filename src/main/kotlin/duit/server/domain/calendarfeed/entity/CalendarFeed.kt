package duit.server.domain.calendarfeed.entity

import duit.server.domain.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction

/**
 * 캘린더 앱에 넣어 두는 [user] 의 구독 주소. 한 사람에 하나이고, 주소를 아는 앱은 로그인하지 않아도 받아 간다.
 * 닫으면 행을 지운다. 다시 만들면 주소가 바뀐다
 */
@Entity
@Table(
    name = "calendar_feeds",
    uniqueConstraints = [UniqueConstraint(name = "uk_calendar_feeds_token", columnNames = ["token"])],
)
class CalendarFeed(
    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    val user: User,

    token: String,

    content: CalendarFeedContent,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    var nameStyle: DutyNameStyle,

    /** 쉬는 날도 넣는다 */
    @Column(nullable = false)
    var includesDaysOff: Boolean,

    /** 시각에 맞춰 넣는다. false 면 하루 종일 일정이다 */
    @Column(nullable = false)
    var timed: Boolean,
) {
    @Id
    val userId: Long? = null

    /** 주소에 들어가는 추측할 수 없는 값 */
    @Column(nullable = false, length = TOKEN_LENGTH)
    var token: String = token
        protected set

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    var content: CalendarFeedContent = content
        protected set

    /** 넣을 것이 달라지면 주소도 바꾼다. 근무를 보라고 준 주소에서 북마크한 공고가 보이면 안 된다 */
    fun changeContent(content: CalendarFeedContent, newToken: String) {
        if (this.content == content) return
        this.content = content
        token = newToken
    }

    companion object {
        const val TOKEN_LENGTH = 32
    }
}

/** 주소에 들어가는 것 */
enum class CalendarFeedContent {
    /** 내 근무 */
    DUTY,

    /** 북마크한 것의 마감 */
    DEADLINE,
}

/** 캘린더에 근무를 적는 법 */
enum class DutyNameStyle {
    /** 나이트 */
    NAME,

    /** N */
    LETTER,

    /** 23–07 */
    HOURS,
}
