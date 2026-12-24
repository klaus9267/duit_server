package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobShiftTime
import duit.server.domain.job.reading.ShiftPattern.ALL_SHIFTS
import duit.server.domain.job.reading.ShiftPattern.DAY
import duit.server.domain.job.reading.ShiftPattern.DAYTIME
import duit.server.domain.job.reading.ShiftPattern.DAY_EVENING
import duit.server.domain.job.reading.ShiftPattern.DAY_NIGHT
import duit.server.domain.job.reading.ShiftPattern.EVENING
import duit.server.domain.job.reading.ShiftPattern.EVENING_NIGHT
import duit.server.domain.job.reading.ShiftPattern.NIGHT
import duit.server.domain.job.reading.ShiftPattern.REGULAR
import duit.server.domain.job.reading.ShiftPattern.ROTATING
import duit.server.domain.job.reading.ShiftPattern.THREE
import duit.server.domain.job.reading.ShiftPattern.TWO

/**
 * 공고에 적힌 근무 시간. 병원마다 적는 방식이 달라, 글에 있는 시간을 모두 이해했을 때만 [shifts] 를 채운다.
 * 앱의 `job_work_hours.dart`·`job_roster.dart` 와 같은 규칙이고, 화면에 보여 줄 문장을 만드는 부분은 앱에만 있다.
 */
internal class WorkHours private constructor(
    private val shifts: List<ShiftHours>,
    /** 근무를 도는 방식. 여러 자리를 뽑으면 둘 이상이다 */
    private val patterns: List<ShiftPattern>,
    /** 등록한 시간과 다른 글이 있어 어느 쪽이 맞는지 알 수 없는지 */
    private val isInDoubt: Boolean,
) {
    /** 자리마다의 근무: 도는 병동이면 하나, "3교대 또는 상근" 을 뽑으면 둘. 알 수 없으면 비어 있다 */
    val jobs: List<Set<JobShiftTime>>
        get() {
            if (isInDoubt) return emptyList()
            val drawn = shifts.flatMapTo(mutableSetOf()) { it.times }
            if (patterns.isEmpty()) return listOfNotNull(drawn.takeIf { it.isNotEmpty() })
            return patterns.mapNotNull { it.times(drawn) }
        }

    companion object {
        /**
         * 근무 시간 칸 [raw] 를 읽는다. 시간 칸이 모든 근무를 늘어놓거나 비어 있으면 제목 [title] 이 어느 근무인지 말하고,
         * 시간 칸을 9시~18시로 둔 채 업무 내용 [duties] 에 근무를 적기도 한다. [alsoTyped] 는 급여·자격 칸처럼 근무가 함께 적히는 글이다.
         */
        fun read(raw: String, title: String, duties: String, alsoTyped: String): WorkHours {
            var text = normalize(raw)

            // 고용24는 병원이 적은 글을 "평일 : …, 주 5일 근무, 평균근무시간 : 40" 으로 감싼다. 야간 근무여도 그렇다
            var days: Int? = null
            text = text.replaceFirst(averageHours, "")
            daysEnd.find(text)?.let {
                days = it.group(1)!!.toInt()
                text = text.removeRange(it.range)
            }
            text = text.replaceFirst(weekdayLabel, "").appTrim()
                .replaceFirst(weekdayOnly, "")
                .replace(hoursLabel, "")
            if (JobText.clean(text).isEmpty()) text = ""
            var (patterns, isDedicated) = patternsIn(title)
            days = days ?: daysAWeek.find(text)?.group(1)?.toInt()

            val reading = HoursText(text, days)
            var shifts = named(reading.shifts)
            val (written, writtenDedicated) = patternsIn(text)
            var others = reading.others
            val elsewhere = normalize(duties)
            // 교대 자리와 아닌 자리를 함께 뽑는 공고는 업무 내용으로 가를 수 없다
            if (reading.isUnderstood && shifts.size < 2 && !regular.found(elsewhere)) {
                val listed = listedIn(elsewhere, shifts, days)
                if (listed != null) {
                    shifts = listed.first
                    others = others + listed.second
                } else if (written.isEmpty() && patterns.all { it == ROTATING }) {
                    turnsIn(elsewhere).takeIf { it.isNotEmpty() }?.let { patterns = it }
                }
            }

            // "간호사 2명, E-keep 간호사 1명" 의 시간은 다른 간호사의 것이기도 하다
            if (isDedicated && patterns.size == 1 && hiresOthers(title)) {
                patterns = (patternsOf(shifts, keepsApart = false) + patterns).distinct()
            }
            // 제목은 이 자리의 것이고, 시간은 병동 전체의 것일 수 있다
            val only = only(patterns, shifts)
            val isNarrowed = only != null && only.size < shifts.size
            if (only == null) {
                patterns = emptyList()
                isDedicated = false
            } else {
                shifts = only
            }
            if (patterns.all { it == ROTATING }) {
                val byHours = patternsOf(shifts, keepsApart = isDedicated || writtenDedicated)
                val byWeekday = shifts.any { it.isWeekdays }
                if (byHours.isNotEmpty()) {
                    patterns = byHours
                } else if (byWeekday && written.none { it.takesTurns }) {
                    patterns = emptyList()
                } else if (byWeekday || patterns.isEmpty()) {
                    patterns = written
                }
            }
            // 교대 병동과 평일 외래를 한 공고로 뽑는다
            if (reading.hasWeekdayHours && REGULAR !in patterns && patterns.any { it.takesTurns } && written.any { it.takesTurns }) {
                patterns = patterns + REGULAR
                if (shifts.all { it.isWeekdays }) shifts = emptyList()
            }
            // 시간 하나로 교대 근무를 다 말할 수 없고, 기본값인 9시~18시가 나이트의 시간일 수도 없다
            val isPart = shifts.size == 1 &&
                (patterns.any { it.takesTurns } || patterns.singleOrNull() == NIGHT && shifts.single().time != JobShiftTime.NIGHT)
            if (isPart) shifts = emptyList()

            val typed = normalize(alsoTyped)
            val all = "$text\n$elsewhere\n$typed"
                .replace(nightsAndOffs) { "나이트 ${it.group(1)}개, 오프 ${it.group(2)}개" }
            val counted = buildList {
                if (tellsCount(all, offs, 6..16)) addAll(offs)
                if (NIGHT !in patterns && tellsCount(all, nights, 3..9)) addAll(nights)
            }
            val more = others.filter { (_, rest) ->
                HoursText.saysMore(counted.fold(rest) { left, pattern -> left.replace(pattern, "") }, isDrawn = shifts.isNotEmpty(), days = days)
            }
            val isUnclear = isPart && reading.others.isEmpty()
            // 시간을 다 그리지 못했으면 공고의 글이 그대로 남는다
            val isWhole = isNarrowed || if (shifts.isEmpty()) {
                reading.shifts.isNotEmpty() || !patterns.containsAll(written) || !reading.isUnderstood && more.isNotEmpty()
            } else {
                written.any { !it.saysLess && it !in patterns }
            }
            val hasText = isUnclear || if (isWhole) text.isNotEmpty() else more.any { it.line.isNotEmpty() } || more.size > 1
            if (patterns.isEmpty() && shifts.isEmpty() && !hasText) patterns = patternsTyped(typed)

            val saysOtherwise = saysOtherwise(
                elsewhere,
                text,
                known = shifts + reading.shifts + HoursText.stretchesIn(text).map { it.shift },
                isByDay = patterns.all { it.saysLess || it == DAY } && shifts.all { it.time == JobShiftTime.DAY } &&
                    (shifts.isNotEmpty() || patterns.isNotEmpty()),
                hasNights = patterns.any { it.hasNights } || shifts.any { it.time == JobShiftTime.NIGHT },
            )
            return WorkHours(
                shifts = shifts,
                patterns = patterns,
                isInDoubt = saysOtherwise && !isUnclear && (shifts.isNotEmpty() || patterns.isNotEmpty() && !hasText),
            )
        }

        private val averageHours = appRegex("""\s*,\s*평균근무시간\s*:\s*([\d.]+)\s*$""")
        private val daysEnd = appRegex("""\s*,\s*주\s*(\d)일\s*근무\s*$""")
        private val weekdayLabel = appRegex("""^\s*평일\s*:\s*(?=\S)""")
        private val weekdayOnly = appRegex("""^평일\s*:?\s*$""")
        private val hoursLabel = appRegex("""\(근무\s*시간\)\s*:?\s*""")
        private val daysAWeek = appRegex("""주\s*([1-7])\s*일(?!\s*(?:휴|off))""")

        /**
         * 업무 내용 [duties] 가 등록한 시간 [registered] 에 없는 것을 말하는지: 다른 시간, 낮 근무인데([isByDay]) 밤 근무,
         * 밤 근무가 있는데([hasNights]) 없다는 말
         */
        private fun saysOtherwise(
            duties: String,
            registered: String,
            known: List<ShiftHours>,
            isByDay: Boolean,
            hasNights: Boolean,
        ): Boolean {
            if (known.isNotEmpty()) {
                // "D.06:40~16:10" 처럼 근무로 읽지 못한 곳에 있을 수 있다
                val times = clockTime.findAll(registered)
                    .mapTo(mutableSetOf()) { (it.group(1)!!.toInt() * 60 + it.group(2)!!.toInt()) % HALF_DAY }
                val isOther = HoursText.stretchesIn(duties).any { (line, _, shift) ->
                    !notOfWork.found(line) &&
                        known.none { it.start == shift.start && it.end == shift.end } &&
                        !(shift.start % HALF_DAY in times && shift.end % HALF_DAY in times)
                }
                if (isOther) return true
            }
            return when {
                isByDay -> nightsToo.found(registered) || byNight.found(duties)
                hasNights -> withoutNights.findAllFrom(duties) { !ofDayJobs.found(duties.lineBefore(it)) }.any()
                else -> false
            }
        }

        private const val HALF_DAY = DAY_MINUTES / 2
        private val clockTime = appRegex("""(\d{1,2})\s*[:;]\s*(\d{2})""")

        /** 근무 시간이 아닌 시각 */
        private val notOfWork =
            appRegex("""면접|접수|문의|연락|통화|전화|상담|진료|외래\s*시간|운영|회진|셔틀|통근|행사|설명회|일시""")

        /** "병동 교대 간호사", "N 근무 가능자", "24시 8일". "3교대 근무는 아니며", "야간 수당 별도" 는 아니다 */
        private val byNight = appWords(
            """(?:[23]\s*교대|교대\s*(?:근무|제|간호)|(?:나이트|야간)\s*(?:근무|전담|당직|간호)|""" +
                """(?<![a-z])n(?:ight)?\s*(?:-?\s*keep|근무)|""" +
                """(?<!\d)24\s*시간?\s*(?:근무|교대|\d{1,2}\s*일))""" +
                """(?![^\n]*(?:없|제외|안\s*함|않|아니|아님|아닌|지치|수당))""",
        )

        /** "야간근무는 없습니다". 병동 시간 옆의 "외래: 야간근무 없음" 은 [ofDayJobs] 로 뺀다 */
        private val withoutNights =
            appWords("""(?:나이트|야간)\s*(?:근무)?\s*[은는이가]?\s*(?:없|안\s*함|하지\s*않)""")
        private val ofDayJobs = appRegex("외래|상근|주간|검진|데이")

        /**
         * 업무 내용 [duties] 에 늘어놓은 근무와, 다른 말이 더 있는 줄. 이 자리의 근무일 때만 준다: 데이·이브닝·나이트를
         * 부르거나, 시간 칸의 시간 [given] 이 그 안에 있다
         */
        private fun listedIn(duties: String, given: List<ShiftHours>, days: Int?): Pair<List<ShiftHours>, List<HoursLine>>? {
            val reading = HoursText(duties, days, mayShareNames = true)
            val listed = named(reading.shifts)
            if (listed.size < 2 || listed.any { it.name.isEmpty() }) return null
            val isThisJob = listed.mapTo(mutableSetOf()) { it.name }.count { it in ShiftHours.WARD_NAMES } > 1 ||
                listed.any { shift -> given.any { it.start == shift.start && it.end == shift.end } }
            if (!isThisJob) return null
            return listed to reading.others.filter { it.line != it.rest }
        }

        /** "병동 간호(3교대 근무)". "3교대에 지치신 선생님" 은 아니다 */
        private fun turnsIn(duties: String): List<ShiftPattern> =
            turns.findAll(duties).map { if (it.group(1) == "3") THREE else TWO }.distinct().toList()

        /** 급여·자격 칸에 자리마다 한 줄씩 적은 것: "병동 3교대 야간근무 6개 기준", "간호사(외래) - 상근(1명)" */
        private fun patternsTyped(text: String): List<ShiftPattern> = text.split('\n')
            .filterNot(ofOthers::found)
            .flatMap { line -> turnsIn(line) + listOfNotNull(REGULAR.takeIf { "간호사" in line && regular.found(line) }) }
            .distinct()

        private val ofOthers = appRegex("조무사|보호사|기사|약사|사무|보안|위생사|치료사|선사|병리사")

        private const val A_NIGHT = "(?:나이트|야간|(?<![a-z])n(?:ight)?(?![a-z]))"

        /** "night / off : 8개 / 10개" */
        private val nightsAndOffs =
            appWords("""$A_NIGHT\s*/\s*(?:off|오프)\s*:?\s*(\d{1,2})\s*[개일]?\s*/\s*(\d{1,2})\s*[개일]?""")

        private val offs = listOf(
            // "월 OFF 9개", "한달 off 8개", "월 휴무일 수 10일 이상", "OFF-9회"
            appWords(
                """(?:월|한\s?달|기본|평균|(?<![a-z\d/]))\s*(?:off|오프|휴무)\s*(?:일?\s?수)?""" +
                    """[\s:-]*(?:고정|기본|월)?\s*(\d{1,2})(?:\s*~\s*(\d{1,2}))?\s*(?:개|일|회)""",
            ),
            // "월 9개 OFF", "월 8일 off", "평균 9 off"
            appWords(
                """(?:월|한\s?달|기본|평균)\s*(\d{1,2})(?:\s*~\s*(\d{1,2}))?\s*(?:개|일|회)?\s*(?:off|오프|휴무)""",
            ),
            // "3교대(N3, OFF10)"
            appWords("""(?<![a-z\d/])(?:off|오프)\s*[:-]?\s*(\d{1,2})(?:\s*~\s*(\d{1,2}))?(?!\s*[\d:;시~.-])"""),
        )

        private val nights = listOf(
            // "나이트 월 7개", "N 6개 기준", "월 나이트 3~6회", "N근무5개", "Night 4일"
            appWords(
                """$A_NIGHT\s*(?:근무)?[\s:-]*(?:기본|월)?\s*(\d{1,2})(?:\s*~\s*(\d{1,2}))?\s*(?:개|회|번|일)""" +
                    """(?!\s*(?:부터|당|~|이상|근무|연속|후|휴))""",
            ),
            // "N-7, E-7 기준", "3교대(N : 7)", "나이트6 포함"
            appWords(
                """$A_NIGHT\s?[:-]?\s?(\d)(?:\s*~\s*(\d))?""" +
                    """(?!\s*(?:[\d:;시~.h-]|교대|조|명|인|개월|년|분|주|월|[만천원]|병동|층|차))""",
            ),
        )

        /** [text] 가 한 달 개수를 한 가지로 말하는지 */
        private fun tellsCount(text: String, patterns: List<Regex>, range: IntRange): Boolean = patterns
            .flatMap { it.findAll(text) }
            .map { match -> match.group(1)!!.toInt().let { it to (match.group(2)?.toInt() ?: it) } }
            .filter { (from, to) -> from >= range.first && to <= range.last && to >= from }
            .distinct()
            .size == 1

        /** 글이 말하는 근무 방식("3교대, N전담")과 한 근무만 하는 자리인지 */
        private fun patternsIn(raw: String): Pair<List<ShiftPattern>, Boolean> {
            // "간호사 및 야간전담 방사선사 채용" 의 야간은 다른 직종의 것이다
            val text = raw.replace(nightsOfOthers, "")
            val found = mutableMapOf<ShiftPattern, Int>()
            var dedicated = false
            fun look(pattern: Regex, value: ShiftPattern) {
                val match = pattern.find(text) ?: return
                if (value in found) return
                found[value] = match.start
                dedicated = dedicated || keeps.found(match.value)
            }

            look(three, THREE)
            look(two, TWO)
            if (!threeInRow.found(text)) {
                look(dayEvening, DAY_EVENING)
                look(eveningNight, EVENING_NIGHT)
            }
            look(dayNight, DAY_NIGHT)
            if (DAY_NIGHT !in found && EVENING_NIGHT !in found) look(nightOnly, NIGHT)
            if (DAY_EVENING !in found) look(dayOnly, DAY)
            look(eveningOnly, EVENING)
            if (found.isEmpty() || found.size == 1 && NIGHT in found && !dedicated) look(rotating, ROTATING)
            // "단시간(6H), 상근 08:30~17:30" 은 그 시간의 일부다
            if (!partTime.found(text)) look(regular, REGULAR)
            // "병동 3교대/병동 주간근무/나이트 전담" 은 자리 셋이고, "주간 상근직" 은 하나다
            val isOneOfSeveral = THREE in found || TWO in found || NIGHT in found && dedicated
            val hasDays = REGULAR in found || DAY in found || DAY_EVENING in found || DAY_NIGHT in found
            if (if (isOneOfSeveral) !hasDays else found.isEmpty() && !atNight.found(text)) look(daytime, DAYTIME)

            return found.entries.sortedBy { it.value }.map { it.key } to dedicated
        }

        /** 한 근무만 하는 자리가 있는 제목 [title] 에 다른 간호사 자리도 있는지 */
        private fun hiresOthers(title: String): Boolean =
            title.split(betweenJobs).any { "간호사" in it && !keeps.found(it) }

        private val betweenJobs = appRegex("""[,+/]|및|(?<=사)[와과]\s""")
        private val nightsOfOthers = appRegex("""(?:야간|나이트)\s*전담\s*(?=방사선사|임상병리사|물리치료사|약사)""")

        private const val KEEP = """(?:keep|킵|전담(?!\s*인력|제))"""
        private const val AND = """\s*(?:[/,&·-]|및)?\s*"""
        private const val D = """(?:(?<![a-z])(?<!mid[\s-]?)d(?:ay)?|(?<!미드\s?)데이)"""
        private const val E = "(?:(?<![a-z])e(?:ve(?:ning)?)?|이브닝?)"
        private const val N = "(?:(?<![a-z])n(?:ight)?|나이트|야간)"

        /** "나이트 전담", "N-keep", 그리고 밤에도 일하는 "나이트 간호사" */
        private const val OWN = """(?:\s*-?\s*$KEEP|\s*(?:근무\s*)?간호)"""
        private const val THREE_IN_ROW = """$D$AND$E$AND$N(?!$OWN)(?![a-z])"""

        private val keeps = appWords("$KEEP|nk")
        private val threeInRow = appWords(THREE_IN_ROW)
        private val three = appWords("""3\s*교대|$THREE_IN_ROW""")
        private val two = appWords("""(?<![\d조])2\s*교대""")
        private val dayEvening = appWords("""(?:(?<![a-z])d${AND}e(?![a-z])|데이${AND}이브닝?|$D$AND$E(?![a-z]))""")
        private val eveningNight = appWords("""$E\s*(?:[/,&·]|및)\s*$N(?!$OWN)(?!\s*수당)(?![a-z])""")
        private val dayNight = appWords("""주간?\s*(?:[,·/]|또는|및)\s*야간""")
        private val nightOnly = appWords("""$N$OWN|(?<![a-z])nk(?![a-z가-힣])""")
        private val dayOnly = appWords("$D$OWN")

        /** "데이/이브닝 전담" 의 이브닝은 둘의 것이다 */
        private val eveningOnly = appWords("""(?<!(?:(?<![a-z])d|데이)\s?[/,&·-]?\s?)$E$OWN""")
        private val rotating = appWords("""교대(?!\s*가능)""")
        private val daytime = appWords("""주간\s*(?:근무|전담)""")
        private val atNight = appWords("""(?:야간|나이트)(?!\s*(?:근무)?\s*(?:없|x))""")
        private val regular = appWords("""상근|통상\s*근무|(?<!반)일근|주근제|상주(?=\s*(?:근무|직|:))""")
        private val partTime = appWords("""단시간|(?<!로)시간제(?!공)|파트\s?타임""")
        private val turns = appWords("""([23])\s*교대(?:제|\s*근무)?(?=\s*(?:\n|$|[,.()/:·-]|가능|야간|기준))""")

        /** "N 근무 가능자" 가 낮 근무 시간 아래에 있다 */
        private val nightsToo = appWords("""$N\s*근무\s*(?:도\s*)?가능""")

        /** 근무 이름이 붙은 시간들이 스스로 말하는 방식. [keepsApart] 는 그중 일부가 한 근무만 하는 자리인지 */
        private fun patternsOf(shifts: List<ShiftHours>, keepsApart: Boolean): List<ShiftPattern> {
            val names = shifts.mapTo(mutableSetOf()) { it.name }
            val day = "데이" in names || "주간" in names
            val evening = "이브닝" in names
            val night = "나이트" in names || "야간" in names
            val pattern = when {
                day && evening && night -> if (keepsApart) ALL_SHIFTS else THREE
                day && evening -> DAY_EVENING
                evening && night -> EVENING_NIGHT
                day && night -> DAY_NIGHT
                names.size > 1 -> null
                evening -> EVENING
                night -> NIGHT
                "데이" in names -> DAY
                else -> null
            } ?: return emptyList()
            // "3교대: D …, E …, N … 상근직: 월~금 …"
            return listOfNotNull(pattern, REGULAR.takeIf { shifts.any { it.isWeekdays || it.name == "상근" } })
        }

        /** "07:00~15:00 / 14:00~22:00 / 21:30~08:00" 은 이름이 없어도 데이·이브닝·나이트로 읽힌다 */
        private fun named(shifts: List<ShiftHours>): List<ShiftHours> {
            if (shifts.size == 1) {
                // 하나뿐인 시간은 다른 것과 가를 이름이 필요 없다
                val shift = shifts.single()
                return if (shift.isWeekdays || shift.name in loneNames) shifts else listOf(shift.copy(name = ""))
            }
            val named = shifts.filter { it.name.isNotEmpty() }
            if (named.size == shifts.size) {
                if (shifts.none { it.name == "이브닝" }) return shifts
                return shifts.map {
                    when (it.name) {
                        "주간" -> it.copy(name = "데이")
                        "야간" -> it.copy(name = "나이트")
                        else -> it
                    }
                }
            }
            // "08:30~17:30, 토요일 08:30~12:30"
            if (shifts.size - named.size == 1 && named.isNotEmpty() && named.all { it.isWeekend }) {
                return shifts.map { if (it.name.isEmpty()) it.copy(name = "평일") else it }
            }
            val times = shifts.mapTo(mutableSetOf()) { it.time }
            if (times.size == shifts.size && named.all { it.name in ShiftHours.WARD_NAMES }) {
                // 시간이 둘이면 데이와 이브닝이다. 낮과 밤은 자리가 둘일 수 있어 공고가 말한 대로 둔다
                if (named.isNotEmpty() || shifts.size == 3 || JobShiftTime.NIGHT !in times) {
                    return shifts.map { it.copy(name = it.time.displayName) }
                }
            }
            // 이름이 있는 시간과 없는 시간이 섞이면 가를 수 없다
            return if (named.isEmpty()) shifts else emptyList()
        }

        private val loneNames = setOf("데이", "이브닝", "나이트", "EN", "주간", "야간")

        /** 나이트만 하는 자리도 모든 근무의 시간을 적기도 한다. 그 자리의 시간만 남긴다. 제목과 시간이 맞지 않으면 null */
        private fun only(patterns: List<ShiftPattern>, shifts: List<ShiftHours>): List<ShiftHours>? {
            if (patterns.size != 1 || shifts.size < 2) return shifts
            val keep = when (patterns.single()) {
                NIGHT -> setOf("나이트", "야간")
                DAY -> setOf("데이", "주간")
                EVENING -> setOf("이브닝")
                DAY_EVENING -> setOf("데이", "이브닝")
                EVENING_NIGHT -> setOf("이브닝", "나이트")
                else -> return shifts
            }
            val kept = shifts.filter { it.name in keep }
            if (kept.isNotEmpty()) return kept
            return if (shifts.any { it.name in ShiftHours.WARD_NAMES }) null else shifts
        }

        private const val WIDE = "：～∼〜–—−；（）＊，"
        private const val PLAIN = ":~~~---;()*,"
        private val blanksInLine = appRegex("[$BLANKS_IN_LINE]+")

        private fun normalize(raw: String): String = raw.replace("\r\n", "\n")
            .map { char ->
                when (char) {
                    in WIDE -> PLAIN[WIDE.indexOf(char)]
                    in '０'..'９' -> '0' + (char - '０')
                    '\r' -> '\n'
                    else -> char
                }
            }
            .joinToString("")
            .split('\n')
            .map { it.replace(blanksInLine, " ").appTrim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }
}
