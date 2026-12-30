package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobPosting
import duit.server.domain.job.entity.SelectionDay
import duit.server.domain.job.entity.SelectionSchedule
import duit.server.domain.job.entity.SelectionStep
import java.time.LocalDate

/**
 * 공고 글에서 서류 발표, 면접, 최종 발표 날짜를 읽는다. 지원한 사람이 이 날짜를 믿고 기다리므로 확실한 것만 읽고 나머지는 비워 둔다.
 *
 * - 마감일이 정해진 공고만 읽는다. 발표와 면접은 마감한 날이나 그 뒤여야 한다. 하나라도 어긋나면 지난 공고의 글을 그대로 둔 것이므로
 *   그 글의 날짜를 모두 버린다
 * - 무엇의 날인지는 날짜 바로 앞의 말로 안다. "합격자 발표" 처럼 무엇의 발표인지 없으면 그 단락의 제목("○ 2차 면접전형")을 따른다
 * - "1월 중", "20일경", "20일부터" 처럼 날을 정하지 않은 것은 읽지 않는다
 * - 직종마다 일정이 달라 한 단계에 날짜가 여럿이거나 단계의 순서가 맞지 않으면 읽지 않는다
 */
object SelectionScheduleReader {

    /** 칸마다 읽는 글자 수. 이유는 [JobTraitReader] 와 같다 */
    private const val READ_LIMIT = 3_000

    /** 마감하고 최종 발표까지 걸리는 날. 봄에 뽑아 가을에 발표하는 곳도 이 안에 끝난다 */
    private const val LONGEST_DAYS = 180L

    /** 전형 일정을 적는 칸. 날짜를 읽은 첫 칸만 쓴다 */
    private val TEXTS = listOf(JobPosting::selMthd, JobPosting::jobCont, JobPosting::rcptMthd, JobPosting::etcHopeCont)

    private val INTERVIEW_ROUND = appRegex("""\d\s?차|실무|임원|최종""")

    /** @return 날짜를 하나도 읽지 못하면 null */
    fun read(posting: JobPosting): SelectionSchedule? {
        val closesOn = posting.expiresAt?.toLocalDate() ?: return null
        return TEXTS.firstNotNullOfOrNull { text -> text.get(posting)?.let { read(it, closesOn) } }
    }

    internal fun read(text: String, closesOn: LocalDate): SelectionSchedule? {
        val dates = SelectionDateReader(closesOn).read(JobText.decode(text.take(READ_LIMIT)))
        val possible = closesOn..closesOn.plusDays(LONGEST_DAYS)
        if (dates.any { it.day.on !in possible }) return null

        val days = listOfNotNull(
            dates.onlyDayOf(SelectionDateKind.DOCUMENT_RESULT)?.let { SelectionStep.DOCUMENT_RESULT to it },
            interviewIn(dates)?.let { SelectionStep.INTERVIEW to it },
            finalResultIn(dates)?.let { SelectionStep.FINAL_RESULT to it },
        )
        val inOrder = days.zipWithNext().all { (before, after) -> before.second.last <= after.second.on }
        return if (days.isEmpty() || !inOrder) null else SelectionSchedule.of(days.toMap()::get)
    }

    private fun List<SelectionDate>.onlyDayOf(kind: SelectionDateKind): SelectionDay? =
        filter { it.kind == kind }.map(SelectionDate::day).distinct().singleOrNull()

    /** 면접이 여러 차례면 처음 것. 몇 차인지 적지 않은 날짜가 여럿이면 직종마다 다른 날이라 고를 수 없다 */
    private fun interviewIn(dates: List<SelectionDate>): SelectionDay? {
        val interviews = dates.filter { it.kind == SelectionDateKind.INTERVIEW }
        val rounds = interviews.mapNotNull { INTERVIEW_ROUND.findAll(it.label).lastOrNull()?.value }.distinct()
        return if (interviews.isNotEmpty() && rounds.size == interviews.size) interviews.minBy { it.day.on }.day
        else dates.onlyDayOf(SelectionDateKind.INTERVIEW)
    }

    /** "최종 합격자 발표" 가 따로 없으면 마지막 면접의 결과가 최종 발표다 */
    private fun finalResultIn(dates: List<SelectionDate>): SelectionDay? {
        if (dates.any { it.kind == SelectionDateKind.FINAL_RESULT }) return dates.onlyDayOf(SelectionDateKind.FINAL_RESULT)
        val lastInterview = dates.filter { it.kind == SelectionDateKind.INTERVIEW }.maxOfOrNull { it.day.last }
        return dates.filter { lastInterview == null || it.day.on >= lastInterview }
            .onlyDayOf(SelectionDateKind.INTERVIEW_RESULT)
    }
}

private enum class SelectionDateKind { DOCUMENT_RESULT, INTERVIEW, INTERVIEW_RESULT, FINAL_RESULT }

/** 무엇의 날인지 아는 날짜. [label] 은 날짜 앞에 적은 말이다 */
private class SelectionDate(val kind: SelectionDateKind, val day: SelectionDay, val label: String)

/** 글을 한 줄씩 읽으며 날짜마다 무엇의 날인지 찾는다 */
private class SelectionDateReader(private val closesOn: LocalDate) {

    /** 전형의 단계. 차례는 [STAGE] 의 묶음과 같다 */
    private enum class Stage { DOCUMENT, INTERVIEW, FINAL, OTHER_TEST }

    /** 한 단계를 적은 단락. [mark] 는 그 제목의 글머리표다 */
    private class Section(val stage: Stage, val mark: Char?)

    private var section: Section? = null

    fun read(text: String): List<SelectionDate> = text.replace('\r', '\n').split('\n').flatMap { line ->
        val dates = WrittenDate.findAll(line, closesOn)
        if (dates.isEmpty()) {
            enter(line)
            emptyList()
        } else {
            readDates(line, dates)
        }
    }

    /** 한 단계만 말하는 짧은 줄은 단락의 제목이다. 제목과 같은 글머리표로 다른 이야기를 시작하면 그 단락은 끝난다 */
    private fun enter(line: String) {
        val text = outside(line).appTrim()
        val title = listOf(text.split(':', '：').first(), text).firstOrNull(STAGE::found).orEmpty()
        val stage = STAGE.findAll(title).map(::stageOf).distinct().singleOrNull()
        val mark = markOf(text)
        if (stage != null && title.count { !it.isWhitespace() } <= TITLE_LENGTH) {
            section = Section(stage, mark)
        } else if (mark != null && (mark == BRACKET || mark == section?.mark)) {
            section = null
        }
    }

    private fun readDates(line: String, dates: List<WrittenDate>): List<SelectionDate> {
        val labels = dates.indices.map { line.substring(if (it == 0) 0 else dates[it - 1].end, dates[it].start) }
        // "일정: 1.8(금) 서류 발표 - 1.12(화) 면접" 처럼 이름을 뒤에 적은 줄은 짝을 잘못 지을 수 있다
        if (dates.size > 1 && !STAGE.found(outside(labels.first()))) return emptyList()

        val mark = markOf(line.appTrim())
        return dates.zip(labels).mapNotNull { (date, label) ->
            val kind = kindOf(outside(label), mark)
            date.day
                ?.takeIf { it.until == null || kind == SelectionDateKind.INTERVIEW }
                ?.let { day -> kind?.let { SelectionDate(it, day, label) } }
        }
    }

    private fun kindOf(label: String, mark: Char?): SelectionDateKind? {
        val named = STAGE.findAll(label).lastOrNull()
        if (named != null) section = Section(stageOf(named), mark)
        // 단계와 날짜 사이에 다른 말이 있으면 다른 일의 날이다. "면접 합격자 서류 제출 : 1월 20일"
        if (!ONLY_THE_DAY.found(label.substring(named?.end ?: 0))) return null

        val said = label.substring(named?.start ?: 0)
        val hasResult = RESULT.found(said)
        val hasNotice = NOTICE.found(said)
        return when (section?.stage) {
            Stage.DOCUMENT -> SelectionDateKind.DOCUMENT_RESULT.takeIf { hasResult || hasNotice }
            Stage.INTERVIEW -> when {
                hasResult -> SelectionDateKind.INTERVIEW_RESULT
                // "면접 통보" 는 면접을 보러 오라는 것인지 결과인지 알 수 없다
                hasNotice -> null
                named != null || SCHEDULE.found(said) -> SelectionDateKind.INTERVIEW
                else -> null
            }
            Stage.FINAL -> SelectionDateKind.FINAL_RESULT.takeIf { hasResult || hasNotice }
            Stage.OTHER_TEST, null -> null
        }
    }

    private fun stageOf(match: MatchResult): Stage = Stage.entries.first { match.group(it.ordinal + 1) != null }

    /** 괄호 안의 말을 뺀다. "면접전형(서류전형 합격자)" 은 면접이다. "2차(면접시험)" 은 그 차례의 이름이라 남긴다 */
    private fun outside(text: String): String = text.replace(NAMED_ROUND, "$1 $2").replace(PARENTHESES, " ")

    /** 번호와 괄호는 무엇이든 같은 글머리표로 본다 */
    private fun markOf(text: String): Char? = when {
        text.isEmpty() -> null
        text.first() in "[<【〈《" -> BRACKET
        NUMBERED.found(text) -> '1'
        else -> text.first().takeIf { !it.isLetterOrDigit() || it in "ㅇㅁoO" }
    }

    companion object {
        /** 띄어쓰기를 빼고 센다 */
        private const val TITLE_LENGTH = 15

        private const val BRACKET = '['

        private const val GAP = """\s{0,3}"""
        private val NAMED_ROUND = appRegex("""(\d\s?차)\s?\(([^()]*)\)""")
        private val PARENTHESES = appRegex("""\([^()]*\)""")
        private val NUMBERED = appRegex("""^(?:\d{1,2}|[가-하])\s?[.)]""")

        /** 면접 대상자나 면접 일정을 알리는 날은 서류 결과가 나오는 날이다 */
        private val STAGE = appRegex(
            "(서류$GAP(?:전형|심사|평가|시험|검토|접수|통과|합격|결과|발표)|" +
                "면접$GAP(?:전형|시험|심사)?$GAP(?:대상|(?:일$GAP[정시자]|시간|장소)$GAP(?:및$GAP(?:장소|시간))?$GAP(?:개별|별도)?$GAP(?:안내|공지|통보|통지|발표)))|" +
                "(면접)|(최종)(?!${GAP}면접)|(필기|실기|논술|인성|적성|역량|신체|검진|신원)(?!${GAP}면접)"
        )
        private val RESULT = appRegex("합격|결과|발표")
        private val NOTICE = appRegex("통보|통지|안내|공지|게시|연락")
        private val SCHEDULE = appRegex("""일\s?[시자정]|날짜|일(?![가-힣])""")

        /** 단계의 이름 뒤에 이 말들만 있어야 그 단계의 날이다. 쉼표 같은 것으로 끝나면 날짜는 다음 말의 것이다 */
        private val ONLY_THE_DAY = appRegex(
            """^(?:전형|시험|심사|평가|합격자?(?:\s?공고)?|결과|결정|선정|자(?:\s?공고)?|발표|통보|통지|안내|공지|게시|연락|개별|유선|문자|홈페이지|""" +
                """실시|시행|진행|예정|일\s?[시자정]|날짜|시간|일|및|은|는|\d\s?차|[^가-힣])*+(?<![,;/·→]$GAP)$"""
        )
    }
}
