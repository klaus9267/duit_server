package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobShiftTime

/** 글에서 찾은 근무 시간 한 토막과 그것이 있는 줄 */
internal data class Stretch(val line: String, val match: MatchResult, val shift: ShiftHours)

/** 근무 시간을 뺀 나머지([rest])와 원래 줄 */
internal data class HoursLine(val line: String, val rest: String)

/**
 * 공고의 근무 시간 글에서 시간 범위를 읽어 근무와 휴게를 가른다. 글에 있는 시간을 모두 이해했을 때만 [shifts] 를 채운다.
 * 앱의 `job_work_hours.dart` 의 `_Reading` 과 같은 규칙이다.
 */
internal class HoursText(
    private val text: String,
    /** 화면에 이미 나오는 주 근무 일수 */
    private val days: Int? = null,
    /** "D 07:00~16:00, D 09:00~18:00" 처럼 같은 이름의 근무가 여럿일 수 있는지 */
    private val mayShareNames: Boolean = false,
) {
    var isUnderstood = false
        private set

    var shifts: List<ShiftHours> = emptyList()
        private set

    /** "월~금 09:00~18:00" 처럼 평일의 시간이 있는지. 나머지를 이해하지 못했어도 알 수 있다 */
    var hasWeekdayHours = false
        private set

    /** 시간 말고 다른 말이 더 있는 줄. 글을 이해하지 못했으면 모든 줄 */
    var others: List<HoursLine> = text.split('\n').map { HoursLine(it, it) }
        private set

    init {
        read()
    }

    private fun read() {
        val found = mutableListOf<ShiftHours>()
        val lines = mutableListOf<HoursLine>()
        var inBreaks = false
        var heading = ""
        for (line in text.split('\n')) {
            val matches = range.findAll(line).filter(::isTime).toList()
            if (matches.isEmpty()) {
                // "휴게시간" 만 있는 줄 아래는 휴게 시간이다
                if (breakLine.found(line)) {
                    inBreaks = inBreaks || !digit.found(line)
                } else if ("근무" in line) {
                    inBreaks = false
                }
                heading = line
                lines += HoursLine(line, line)
                continue
            }
            val rest = StringBuilder()
            var from = 0
            val allBreaks = inBreaks || breakLine.found(line)
            var afterBreak = false
            matches.forEachIndexed { index, match ->
                val before = line.substring(from, match.start)
                val after = line.substring(match.end, matches.getOrNull(index + 1)?.start ?: line.length)
                // 휴게는 괄호가 닫히거나 다음 근무 이름이 나올 때까지 이어진다 ("휴게 01:00~02:00, 04:30~05:00")
                val isBreak = allBreaks || endsInBreak(before) || afterBreak && ')' !in before && nameIn(before) == null
                rest.append(before).append(' ')
                if (isBreak) {
                    rest.append("휴게 ")
                } else {
                    val shift = shiftOf(match, before, after, heading) ?: return
                    found += shift
                    hasWeekdayHours = hasWeekdayHours || shift.isWeekdays && !shift.isWeekend
                }
                afterBreak = isBreak
                from = match.end
            }
            rest.append(line.substring(from))
            lines += HoursLine(line, rest.toString())
            heading = ""
        }

        if (lines.any { stray.found(it.rest) }) return
        shifts = distinct(found) ?: return
        isUnderstood = true
        others = lines.filter { saysMore(it.rest, isDrawn = found.isNotEmpty(), days = days) }
    }

    /** 되풀이를 뺀 근무. 같은 이름인데 시간이 다르거나(병동마다 다름) 너무 많으면 null */
    private fun distinct(found: List<ShiftHours>): List<ShiftHours>? {
        val kept = mutableListOf<ShiftHours>()
        for (shift in found) {
            // 근무 안에 든 한두 시간은 이름 없는 휴게다
            val isInside = shift.minutes <= 150 && found.any { it.minutes >= 240 && overlaps(it, shift.start) }
            if (isInside || shift in kept) continue
            val sharesName = shift.name.isNotEmpty() && kept.any { it.name == shift.name } &&
                !(mayShareNames && shift.name in ShiftHours.WARD_NAMES)
            if (shift.minutes < 60 || sharesName) return null
            kept += shift
        }
        return kept.takeIf { it.size <= MAX_SHIFTS }
    }

    private fun overlaps(shift: ShiftHours, minute: Int): Boolean =
        minute >= shift.start && minute < shift.end ||
            minute + DAY_MINUTES >= shift.start && minute + DAY_MINUTES < shift.end

    companion object {
        private const val MAX_SHIFTS = 5

        private const val PART =
            """(?:[(\s]{0,4}(?:익일|명일|다음\s?날|오전|오후|정오|자정|새벽|아침|저녁|밤|낮|AM|PM)[)\s]{0,4}:?\s*)*+"""
        private const val CLOCK =
            """(\d{1,2})(?!\d)(?:\s*[:;]\s*(\d{2})(?!\d)(?:\s*분)?|""" +
                """\s*시(?!간)\s*:?(?:\s*(\d{1,2})\s*분?(?!\d))?)?(?:\s*(AM|PM)(?![A-Za-z0-9_]))?"""

        /** 묶음 1·6 은 앞말(오전·익일), 2~5·7~10 은 시, 분(09:30), 분(9시 30분), AM·PM */
        private val range = appWords("""($PART)(?<![\d.]|\d[,:;])$CLOCK\s*(?:부터|~|-+>?)\s*($PART)$CLOCK""")
        private val digit = appRegex("""\d""")

        /** 시간 말고 이미 따로 읽는 말 */
        private val saidElsewhere = appRegex(
            """[23]?\s*교대(?:제|\s*근무)?|상근(?:직|제)?|상시|통상\s*근무|""" +
                """주간(?=\s*(?:근무|상근))|주\s*\d{2}\s*시간|간호[사부직]|병동""",
        )
        private val daysAWeek = appRegex("""주\s*(\d)\s*일(?:제|\s*근무)?""")

        /** 근무의 길이: "07:00 ~ 15:00 08hr", "(8시간)" */
        private val length = appRegex("""(?<!\d)\d{1,2}\s*(?:hrs?(?![a-z])|시간)""")

        /** 범위를 뺀 뒤 남은 시각 */
        private val stray = appRegex("""\d{1,2}\s*[:;]\s*\d{2}|\d{1,2}\s*시(?![간작설험행])""")
        private val nextDay = appRegex("익일|다음|명일")

        /** "휴게시간 12:00", "(휴게) 12:00". "(휴게 1시간), E 14:00" 의 휴게는 앞 근무의 것이다 */
        private val breakBefore = appRegex(
            """(?:휴게|휴계|휴식|점심|중식|석식|식사|\(\s*휴(?![가-힣])|휴\s*(?=\d|$))(?:[^)]*|[^)\d]*\)[\s:]*)$""",
        )
        private val breakLength =
            appWords("""(?:휴게|휴계|휴식|휴)\s*(?:시간)?\s*:?\s*(?:총|각)?\s*[\d.]+\s*(?:시간|분|h)""")

        /** 휴게만 적은 줄: "휴게시간 : D 12:00~13:00, E 17:00~18:00" */
        private val breakLine = appRegex("""^[^가-힣A-Za-z0-9]*(?:휴게|휴계|휴식|점심)""")
        private val moreTime = appRegex("""^\s*[:;]""")

        private fun endsInBreak(before: String): Boolean = breakBefore.found(before.replace(breakLength, ""))

        /** 나머지를 읽지 못해도 [text] 에 있는 근무 시간과 그 줄 */
        fun stretchesIn(text: String): Sequence<Stretch> = sequence {
            for (line in text.split('\n')) {
                if (breakLine.found(line)) continue
                var from = 0
                for (match in range.findAll(line).filter(::isTime)) {
                    val before = line.substring(from, match.start)
                    from = match.end
                    if (endsInBreak(before)) continue
                    val shift = shiftOf(match, before, after = "", heading = "") ?: continue
                    // "08:30 ~ 17:.30" 은 잘못 친 것이지 17:00 이 아니다
                    if (shift.minutes >= 3 * 60 && !moreTime.found(line.substring(match.end))) yield(Stretch(line, match, shift))
                }
            }
        }

        /** 시간을 뺀 줄 [rest] 에 다른 말이 더 있는지 */
        fun saysMore(rest: String, isDrawn: Boolean, days: Int?): Boolean {
            var left = rest.replace(saidElsewhere, "")
                .replace(daysAWeek) { if (it.group(1) == "$days") "" else it.value }
            if (isDrawn) left = left.replace(length, "")
            return left.replace(namePattern) { if (isDrawn) "" else it.group(NAME_WEEKDAYS).orEmpty() }
                .replace(fillers, "")
                .let(letters::found)
        }

        private val fillers =
            appRegex("""\(?근[무로]\s*시간\)?(?:은|는)?|근무자?|형태|상세|평일|기준|기본|고정|및""")
        private val letters = appRegex("[가-힣A-Za-z0-9]")

        private val timeMark = appWords("[:;시]|AM|PM")

        /** "1-2회", "8~9일" 도 범위처럼 보인다. 시각이면 적어도 한쪽에 분이나 "시" 가 있다 */
        private fun isTime(match: MatchResult): Boolean =
            timeMark.found(match.value) && match.group(2)!!.toInt() <= 24 && match.group(7)!!.toInt() <= 24

        private fun shiftOf(match: MatchResult, before: String, after: String, heading: String): ShiftHours? {
            val startPart = match.group(1).orEmpty()
            val endPart = match.group(6).orEmpty()
            val start = minutesOf(startPart, match.group(2)!!, match.group(3) ?: match.group(4), match.group(5)) ?: return null
            var end = minutesOf(endPart, match.group(7)!!, match.group(8) ?: match.group(9), match.group(10)) ?: return null
            while (end <= start) end += DAY_MINUTES
            val name = nameIn(before) ?: nameAtStart(after) ?: nameIn(heading)
            // "오후 2:30 - 10:30" 의 10:30 은 밤이고, "9시~1시" 의 1시는 낮이다
            val endHasPart = partOf(endPart, match.group(10)) != null
            val startHasPart = partOf(startPart, match.group(5)) != null
            val isMorning = start >= 5 * 60 && start < 12 * 60
            val isNextDay = nextDay.found(endPart) || name == "EN"
            val longest = (if (startHasPart) 14 else if (isMorning) 12 else 16) * 60
            if (!endHasPart && !isNextDay && end - start > longest) {
                val sooner = end - 12 * 60
                if (sooner - start >= 3 * 60) end = sooner
            }
            // 당직보다 긴 시간은 "익일" 이라고 하지 않는 한 잘못 적은 것이다
            if (end - start > 17 * 60 && !isNextDay) return null
            val unnamed = ShiftHours("", start, end)
            // "D 06:00~13:00, E 09:00~16:00" 의 E 는 이브닝이 아니다
            if (name == "이브닝" && codeE.found(before) && end <= 16 * 60) return ShiftHours("E", start, end)
            // 데이 시간 위에 적힌 "(N근무 5개)" 는 그 근무의 이름이 아니다
            val fits = when (name) {
                "데이" -> unnamed.time != JobShiftTime.NIGHT
                "이브닝" -> unnamed.time != JobShiftTime.DAY || start >= 9 * 60
                "나이트", "EN" -> unnamed.time == JobShiftTime.NIGHT
                else -> true
            }
            return if (name == null || !fits) unnamed else ShiftHours(name, start, end)
        }

        private val codeE = appWords("""(?<![a-z])e[\s:(-]*$""")
        private val partOfDay = appWords("오전|오후|정오|자정|새벽|아침|저녁|밤|낮|AM|PM")

        private fun partOf(prefix: String, suffix: String?): String? =
            partOfDay.find(prefix + suffix.orEmpty())?.value?.uppercase()

        private fun minutesOf(prefix: String, hourText: String, minuteText: String?, suffix: String?): Int? {
            var hour = hourText.toInt()
            val minute = minuteText?.toInt() ?: 0
            if (minute > 59) return null
            when (partOf(prefix, suffix)) {
                "오후", "저녁", "PM", "낮" -> if (hour < 12) hour += 12
                "밤" -> if (hour == 12) hour = 0 else if (hour in 6..11) hour += 12
                "오전", "새벽", "아침", "AM" -> if (hour == 12) hour = 0
                "자정" -> hour = 0
            }
            return hour % 24 * 60 + minute
        }

        private const val WEEKDAY = "[월화수목금토일]"
        private const val NAME_WEEKDAYS = 1
        private const val NAME_MIDDAY = 2
        private const val NAME_BOTH = 3
        private const val NAME_DAY = 4
        private const val NAME_EVENING = 5
        private const val NAME_NIGHT = 6
        private const val NAME_PLAIN = 7
        private const val NAME_CODE = 8

        private val namePattern = appWords(
            """(${WEEKDAY}요일\s?부터\s?${WEEKDAY}요일|""" +
                """(?<![가-힣\d])$WEEKDAY(?:요일)?(?:\s?[~,/·-]\s?$WEEKDAY(?:요일)?)++|""" +
                """월수금|화목토|월화목금|수토|${WEEKDAY}요일|평일|주말|""" +
                """(?<![가-힣\d])$WEEKDAY(?=[\s:()]*$))|""" +
                """(미드\s?데이|(?<![a-z])mid\s?-?day)|""" +
                """(이브(?:닝)?나이트)|""" +
                """(데\s*이(?!케어)|(?<![a-z])day(?![a-z])|낮번|낮)|""" +
                """(이\s?브\s?닝?|(?<![a-z])eve(?:n?ing)?(?![a-z])|(?<![a-z])enening|초번|저녁|오후\s?근무)|""" +
                """(나이트|(?<![a-z])(?:night|ngt)(?![a-z])|밤번|밤|심야)|""" +
                """(주간|야간|상근|상주|종일|반일|오전조|오후조|[ab1-4]조)|""" +
                """(?<![a-z0-9])(9a|en|md|ss|d\d|[densmfjpba])(?![a-z])""",
        )
        private val pairOfNames = appRegex("""^\s*[/,&·]\s*$""")
        private val gapBeforeName = appRegex("""^[\s()/·:-]*$""")

        private fun nameIn(text: String): String? {
            val matches = namePattern.findAll(text).toList()
            if (matches.isEmpty()) return null
            // "D/E 근무" 는 둘을 함께 부른 것이라 어느 쪽도 아니다
            if (matches.size > 1) {
                val before = matches[matches.size - 2]
                if (pairOfNames.found(text.substring(before.end, matches.last().start))) return null
            }
            return nameOf(matches.last())
        }

        /** 시간 뒤에 적은 이름: "07:00~16:00 (데이)", "7시 ~ 4시 / 데이" */
        private fun nameAtStart(text: String): String? =
            namePattern.find(text)?.takeIf { gapBeforeName.found(text.substring(0, it.start)) }?.let(::nameOf)

        private fun nameOf(match: MatchResult): String {
            match.group(NAME_WEEKDAYS)?.let { return weekdayName(it) }
            if (match.group(NAME_MIDDAY) != null) return "미드데이"
            if (match.group(NAME_BOTH) != null) return "EN"
            if (match.group(NAME_DAY) != null) return "데이"
            if (match.group(NAME_EVENING) != null) return "이브닝"
            if (match.group(NAME_NIGHT) != null) return "나이트"
            match.group(NAME_PLAIN)?.let { return it.uppercase() }
            return when (val code = match.group(NAME_CODE)!!.uppercase()) {
                "D" -> "데이"
                "E" -> "이브닝"
                "N" -> "나이트"
                else -> code
            }
        }

        private val weekday = appRegex(WEEKDAY)
        private val span = appRegex("[~-]|부터")

        private fun weekdayName(written: String): String {
            if (written.length == 1) return "${written}요일"
            if (written.length == 3 && written.endsWith("요일")) return written
            if (written == "평일" || written == "주말") return written
            val days = weekday.findAll(written.replace("요일", "")).map { it.value }.toList()
            return days.joinToString(if (span.found(written) && days.size == 2) "–" else "·")
        }
    }
}
