package duit.server.domain.deadline.dto

import duit.server.domain.alarm.dto.AlarmTargetType
import duit.server.domain.deadline.entity.DeadlineAlarmPreference
import java.time.LocalDateTime
import java.time.LocalTime

/** 마감 알림이 가리키는 행사·채용공고·봉사 카드 하나 */
data class DeadlineTarget(val type: AlarmTargetType, val id: Long)

/** 한 사용자가 북마크한 공고 하나의 마감과 접수 시작. 언제 알릴지 정하는 데 필요한 값만 담는다 */
data class BookmarkedDeadline(
    val userId: Long,
    val target: DeadlineTarget,
    /** 같은 공고를 가리키는 북마크끼리 같다. 여러 출처에서 북마크했어도 한 번만 알린다 */
    val original: DeadlineTarget,
    /** 같은 공고가 여럿이면 이 값이 작은 것으로 알린다 (우선 출처) */
    val priority: Int,
    /** 모르면 null. 0시면 날짜만 아는 것이라 그날 하루 종일로 본다 ([isDateOnly]) */
    val closesAt: LocalDateTime?,
    /** 접수를 시작하는 때. 모르면 null, 0시면 날짜만 안다 */
    val opensAt: LocalDateTime?,
    /** 북마크한 때를 남기지 않은 예전 북마크는 null */
    val bookmarkedAt: LocalDateTime?,
    val preference: DeadlineAlarmPreference,
) {
    fun isClosed(now: LocalDateTime): Boolean = closesAt?.isDeadlinePassed(now) == true
}

/** 알림 문구에 쓸 이름. 채용공고는 기관명과 공고 제목, 행사·봉사는 제목과 기관명이다 */
data class DeadlineTargetLabel(
    val name: String,
    val detail: String?,
    /** 봉사 카드에 이어진 DU-IT 행사. 봉사 화면이 없는 앱은 이 행사를 연다 */
    val eventId: Long? = null,
)

/** 마감·모집 시작 시각의 0시는 "시각은 모른다" 는 뜻이다. 앱도 그렇게 읽는다 */
internal fun LocalDateTime.isDateOnly(): Boolean = toLocalTime() == LocalTime.MIDNIGHT

/** 마감이 끝나는 순간. 날짜만 아는 마감은 그날이 끝날 때다 */
internal fun LocalDateTime.deadlineEnd(): LocalDateTime = if (isDateOnly()) plusDays(1) else this

internal fun LocalDateTime.isDeadlinePassed(now: LocalDateTime): Boolean = now >= deadlineEnd()
