package duit.server.domain.volunteer.entity

import java.time.DayOfWeek
import java.time.LocalDate

/** 활동 요일. 저장할 때는 월~일 순서의 "1"/"0" 일곱 글자로 둔다 (1365 actWkdy 와 같은 모양) */
object Weekdays {
    private val PATTERN = Regex("[01]{7}")

    fun mask(days: Set<DayOfWeek>): String = DayOfWeek.entries.joinToString("") { if (it in days) "1" else "0" }

    fun parse(mask: String?): Set<DayOfWeek> =
        mask?.takeIf { PATTERN.matches(it) }
            ?.let { m -> DayOfWeek.entries.filterTo(mutableSetOf()) { m[it.ordinal] == '1' } }
            ?: emptySet()

    /** 모양이 맞고 하루라도 켜진 값만 쓴다 */
    fun normalize(mask: String?): String? = mask?.trim()?.takeIf { PATTERN.matches(it) && it.contains('1') }

    /** 짧은 기간(일주일 이하)의 활동은 날짜로 요일을 안다. 길면 모른다 */
    fun ofPeriod(start: LocalDate?, end: LocalDate?): String? {
        if (start == null) return null
        val last = end ?: start
        if (last < start || last > start.plusDays(6)) return null
        return mask(generateSequence(start) { it.plusDays(1) }.takeWhile { it <= last }.mapTo(mutableSetOf()) { it.dayOfWeek })
    }

    /**
     * 여러 회차의 요일을 합친다. 요일을 아는 회차만 본다 — 모르는 회차(VMS 목록, 긴 기간)가 섞였다고
     * 아는 요일까지 지우면 그 카드는 요일 필터에 영영 안 나온다. 모든 회차를 모를 때만 null
     */
    fun union(masks: Collection<String?>): String? =
        masks.filterNotNull().takeIf { it.isNotEmpty() }?.let { known -> mask(known.flatMapTo(mutableSetOf()) { parse(it) }) }
}
