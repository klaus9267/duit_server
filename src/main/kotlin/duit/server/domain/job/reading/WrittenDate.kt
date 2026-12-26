package duit.server.domain.job.reading

import duit.server.domain.job.entity.SelectionDay
import java.time.LocalDate
import java.time.YearMonth

/**
 * 글에 적힌 날짜 하나. [start] 와 [end] 는 줄에서의 자리다.
 * 그날이라고 정하지 않았거나("20일경", "20일부터") 없는 날짜, 함께 적은 요일과 다른 날짜면 [day] 가 null 이다.
 */
internal class WrittenDate private constructor(val start: Int, val end: Int, val day: SelectionDay?) {

    companion object {
        /** 며칠에 걸친 날은 한 주의 평일까지만 본다. 더 길면 날이 아니라 날을 잡는 기간이다 */
        private const val LONGEST_DAYS = 4L

        private const val WEEKDAYS = "월화수목금토일"

        private const val GAP = """\s{0,3}"""
        private const val YEAR = """(20\d{2}|['’‘]\d{2})$GAP[년.\-/]$GAP"""
        private const val IN_KOREAN = """\d{1,2}${GAP}월$GAP\d{1,2}${GAP}일"""
        private const val MONTH_AND_DAY = """(\d{1,2})$GAP[월.\-/]$GAP(\d{1,2})(?!\d)(?:${GAP}일)?\.?"""
        private const val WEEKDAY = """(?:$GAP\($GAP([$WEEKDAYS])(?:요일)?$GAP\))?"""

        /** 2027.1.8.(금), 2027년 1월 8일, '27. 1. 8., 1월 8일, 1. 8.(금). 연도도 요일도 없는 "1.8" 은 날짜인지 알 수 없다 */
        private val DATE = appRegex(
            """(?<![\d.])(?:$YEAR(?=$IN_KOREAN|\d{1,2}$GAP[.\-/])|(?=$IN_KOREAN|\d{1,2}$GAP[./]$GAP\d{1,2}\.?$GAP\($GAP[$WEEKDAYS]))""" +
                MONTH_AND_DAY + WEEKDAY
        )

        /** 앞 날짜에 이어 적은 날짜. "1.14.(목)~1.15.(금)", "14일, 15일" */
        private val LINK = appRegex("""$GAP([~∼〜–\-,·/]|및|부터)$GAP""")
        private val LINKED_DATE = appRegex("""(?:$YEAR)?$MONTH_AND_DAY$WEEKDAY""")
        private val LINKED_DAY = appRegex("""(\d{1,2})(?:${GAP}일|(?=\.?$GAP\($GAP[$WEEKDAYS]))\.?$WEEKDAY""")

        /** 하루씩 늘어놓을 때 쓰는 말. 이어진 날일 때만 며칠에 걸친 것으로 본다 */
        private val LISTING = setOf(",", "·", "/", "및")

        /** 날짜 바로 뒤에 오면 그날이라고 정하지 않은 말이거나, 그 날짜가 다른 일의 날이라는 말. 시각 뒤에 오면("17시 이후") 그날이 맞다 */
        private val NOT_THAT_DAY =
            appRegex("""$GAP(?:[~∼〜]|경|쯤|이후|이전|이내|전후|까지|부터|또는|혹은|[중전후](?![가-힣])|입사|임용|근무|출근|발령|시작)""")

        /** @param closesOn 연도를 적지 않은 날짜는 이날이나 그 뒤에 처음 오는 날로 읽는다 */
        fun findAll(line: String, closesOn: LocalDate): List<WrittenDate> = buildList {
            var match = DATE.find(line)
            while (match != null) {
                val date = read(line, match, closesOn)
                add(date)
                match = DATE.find(line, date.end)
            }
        }

        private fun read(line: String, first: MatchResult, closesOn: LocalDate): WrittenDate {
            val on = dateIn(first, closesOn)
            var until = on
            var end = first.end
            while (true) {
                val link = LINK.matchAt(line, end) ?: break
                val date = LINKED_DATE.matchAt(line, link.end)
                val day = if (date == null) LINKED_DAY.matchAt(line, link.end) ?: break else null
                until = until?.let { before ->
                    val next = date?.let { dateIn(it, before) }
                        ?: day?.let { dateOf(before.year, before.monthValue, it.group(1), it.group(2)) }
                    val last = if (link.group(1) in LISTING) before.plusDays(1) else before.plusDays(LONGEST_DAYS)
                    next?.takeIf { it > before && it <= last }
                }
                end = (date ?: day!!).end
            }
            val isThatDay = on != null && until != null && NOT_THAT_DAY.matchAt(line, end) == null
            return WrittenDate(first.start, end, if (isThatDay) SelectionDay(on!!, until.takeIf { it != on }) else null)
        }

        private fun dateIn(match: MatchResult, notBefore: LocalDate): LocalDate? {
            val (year, month, day) = match.destructured
            val weekday = match.group(4)
            if (year.isNotEmpty()) return dateOf(2000 + year.takeLast(2).toInt(), month.toInt(), day, weekday)
            return listOf(notBefore.year, notBefore.year + 1)
                .firstNotNullOfOrNull { dateOf(it, month.toInt(), day, weekday)?.takeIf { date -> date >= notBefore } }
        }

        private fun dateOf(year: Int, month: Int, day: String?, weekday: String?): LocalDate? {
            val dayOfMonth = day?.toInt() ?: return null
            if (month !in 1..12 || !YearMonth.of(year, month).isValidDay(dayOfMonth)) return null
            return LocalDate.of(year, month, dayOfMonth)
                .takeIf { weekday == null || WEEKDAYS[it.dayOfWeek.ordinal] == weekday.single() }
        }
    }
}
