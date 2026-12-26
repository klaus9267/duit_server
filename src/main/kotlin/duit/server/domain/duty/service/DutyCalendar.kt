package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyTypeDetail
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * 한 사람의 근무표에서 [now] 를 기준으로 셈하는 것. 앱의 달력이 세는 법과 같아야 한다.
 * 근무를 넣지 않은 날은 쉬는 날로 보지 않는다
 */
class DutyCalendar(
    private val duties: Map<LocalDate, DutyTypeDetail>,
    private val now: LocalDateTime,
) {
    private val today: LocalDate = now.toLocalDate()

    /** 근무를 넣은 마지막 날. 그 뒤의 근무는 모른다 */
    val lastDate: LocalDate? = duties.keys.maxOrNull()

    operator fun get(date: LocalDate): DutyTypeDetail? = duties[date]

    /** 그날 시작하는 근무. 쉬는 날이면 null */
    fun shiftOn(date: LocalDate): DutyShift? {
        val duty = duties[date]?.takeIf { it.kind.isShift } ?: return null
        val start = duty.startMinute
        val end = duty.endMinute
        if (start == null || end == null) return DutyShift(date, duty, startsAt = null, endsAt = null)
        val midnight = date.atStartOfDay()
        return DutyShift(
            date = date,
            duty = duty,
            startsAt = midnight.plusMinutes(start.toLong()),
            endsAt = midnight.plusDays(if (end > start) 0 else 1).plusMinutes(end.toLong()),
        )
    }

    /** 지금 하고 있는 근무 */
    fun currentShift(): DutyShift? = listOf(today.minusDays(1), today).mapNotNull(::shiftOn).find { it.isOnAt(now) }

    /** [after] 뒤에 처음 시작하는 근무. 시각을 정하지 않은 근무는 [after] 다음 날부터 본다 */
    fun nextShift(after: LocalDateTime = now): DutyShift? =
        duties.keys.filter { it >= after.toLocalDate() }.sorted().firstNotNullOfOrNull { date ->
            shiftOn(date)?.takeIf { shift -> shift.startsAt?.let { it > after } ?: (date > after.toLocalDate()) }
        }

    /** 기간 안에서 [matches] 인 날. 지금 하고 있는 근무는 남은 쪽이다 */
    fun count(from: LocalDate, to: LocalDate, matches: (DutyTypeDetail) -> Boolean = { true }): DutyCount {
        val dates = duties.filter { (date, duty) -> date in from..to && matches(duty) }.keys.sorted()
        val (finished, left) = dates.partition { date -> shiftOn(date)?.endsAt?.let { it <= now } ?: (date < today) }
        return DutyCount(finished, left)
    }

    /** 오늘부터 [LOOK_AHEAD_DAYS]일 안에서 아직 [LONG_OFF_DAYS]일 이상 남은 가장 가까운 쉬는 때 */
    fun nextLongOff(): DaysOff? = upcomingDaysOff().find { it.daysLeft(today) >= LONG_OFF_DAYS }

    /** 오늘부터 [LOOK_AHEAD_DAYS]일 안에서 앞으로 가장 길게 쉬는 때 */
    fun longestOff(): DaysOff? = upcomingDaysOff().maxByOrNull { it.daysLeft(today) }

    private fun upcomingDaysOff(): List<DaysOff> {
        val runs = mutableListOf<DaysOff>()
        duties.filterValues { it.kind.isOff }.keys.sorted().forEach { date ->
            val last = runs.lastOrNull()
            if (last != null && last.to.plusDays(1) == date) runs[runs.lastIndex] = last.copy(to = date) else runs += DaysOff(date, date)
        }
        return runs.filter { it.to >= today && it.from < today.plusDays(LOOK_AHEAD_DAYS) }
    }

    companion object {
        const val LOOK_AHEAD_DAYS = 70L

        /** 쉬는 때가 시작한 날과 끝나는 날까지 알려면 앞뒤로 이만큼 더 읽는다 */
        const val MARGIN_DAYS = 31L

        const val LONG_OFF_DAYS = 3
    }
}

/** 날짜가 정해진 근무 한 번. 근무 종류에 시각을 적지 않았으면 언제 시작하고 끝나는지 모른다 */
data class DutyShift(
    val date: LocalDate,
    val duty: DutyTypeDetail,
    val startsAt: LocalDateTime?,
    val endsAt: LocalDateTime?,
) {
    fun isOnAt(moment: LocalDateTime): Boolean = startsAt != null && endsAt != null && startsAt <= moment && moment < endsAt
}

data class DutyCount(val finished: List<LocalDate>, val left: List<LocalDate>) {
    val total: Int get() = finished.size + left.size
}

/** 이어서 쉬는 날들 ([to] 도 쉰다) */
data class DaysOff(val from: LocalDate, val to: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(from, to).toInt() + 1

    /** 오늘을 넣어 아직 남은 날. 시작하기 전이면 [days] 와 같다 */
    fun daysLeft(today: LocalDate): Int = minOf(days, ChronoUnit.DAYS.between(today, to).toInt() + 1)
}
