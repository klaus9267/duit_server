package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.service.AssistantDutyAccess
import duit.server.domain.assistant.service.AssistantSuggestions
import duit.server.domain.assistant.service.PreviousDutyAnswerReader
import duit.server.domain.assistant.ui.DutyWidgets
import duit.server.domain.assistant.ui.ServerActionSpec
import duit.server.domain.assistant.ui.ServerActionType
import duit.server.domain.assistant.ui.ServerWidget
import duit.server.domain.duty.service.DaysOff
import duit.server.domain.duty.service.DutyCalendar
import duit.server.domain.duty.service.DutyCount
import duit.server.domain.duty.service.DutyReader
import duit.server.domain.duty.service.DutySpaceRole
import duit.server.domain.duty.service.DutySpaceRoleReader
import duit.server.domain.wake.WakeAlarmSettingsReader
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * 내 근무표에서 근무 종류와 시각만 읽는다. 사용자가 읽어도 된다고 하기 전에는 묻는 카드만 띄운다.
 *
 * - 친구 근무, 일지, 급여를 읽는 도구는 만들지 않는다
 * - 세고 견주는 일은 [DutyCalendar] 가 한다. 모델은 결과를 말로 옮기기만 한다
 * - 근무표를 본 답은 다음 대화에 남지 않는다([ToolOutput.fromDuties]). 이어서 묻는 말에 답할 수 있게 바로 앞의 답을 함께 준다
 */
@Component
class GetMyDutiesTool(
    private val dutyAccess: AssistantDutyAccess,
    private val dutyReader: DutyReader,
    private val dutySpaceRoleReader: DutySpaceRoleReader,
    private val wakeAlarmSettingsReader: WakeAlarmSettingsReader,
    private val previousAnswerReader: PreviousDutyAnswerReader,
) : AssistantTool {
    private val json = JsonNodeFactory.instance

    override val name = NAME
    override val description = "내 근무표: 기간 안의 근무별 횟수(끝난 것과 남은 것), 날짜별 근무와 시각, 지금 하는 근무, 다음 근무, 다음 긴 오프. " +
        "읽어도 되는지는 앱이 사용자에게 묻는다. rosterUntil 뒤는 근무표를 넣지 않아 모르는 날이다. " +
        "previousAnswer 는 앞서 근무표를 보고 한 답이고, 그 답에 이어서 묻는 말일 때만 참고한다"
    override val readOnly = true
    override val parameters: ObjectNode = JsonSchema.obj(
        "from" to JsonSchema.string("시작일 YYYY-MM-DD (기본: 그 달 1일)", 10),
        "to" to JsonSchema.string("마지막 날 YYYY-MM-DD (기본: 그 달 마지막 날). 둘 다 없으면 이번 달", 10),
        "show" to JsonSchema.string(
            "횟수나 긴 오프를 물었을 때 화면에 함께 그릴 것. long_off 는 다음 긴 오프, 나머지는 그 근무를 칠한 한 달 달력",
            enum = SHOWS,
        ),
    )

    // 읽어도 되는지 묻기 전에도 보이는 글이라 근무표를 읽는다고 하지 않는다
    override fun status(args: ToolArgs) = "답을 준비하고 있어요"

    override fun execute(args: ToolArgs, context: ToolContext): ToolOutput {
        val userId = context.scope.userId
        val question = Question.of(args, context.now.toLocalDate())
        return when {
            !dutyReader.hasDuties(userId) -> ToolOutput(noRoster(userId, context), fromDuties = true)
            !dutyAccess.isAllowed(userId) -> ToolOutput(askFirst(context))
            else -> ToolOutput(read(userId, question, context), fromDuties = true)
        }
    }

    private fun noRoster(userId: Long, context: ToolContext): ObjectNode {
        if (context.viaScript) throw ToolFailure("넣어 둔 근무표가 없습니다. 스크립트가 아니라 $NAME 를 바로 부르세요")
        context.output.leaveUncounted()
        val role = roleOf(userId)
        val note = when (role) {
            DutySpaceRole.NURSE -> "아직 근무표가 없다고 하고, $IMPORT_HINT"
            DutySpaceRole.STUDENT -> "아직 근무표가 없다고 하고, 입사하면 근무표 사진 한 장으로 넣고 그때부터 나이트와 오프를 세어드린다고 한다"
            DutySpaceRole.WAITING -> "아직 근무표가 없다고 하고, 발령 나면 근무표 사진 한 장으로 넣고 그때부터 나이트와 오프를 세어드린다고 한다"
            null -> "듀잇에 넣은 근무표가 없어 알 수 없다고만 한다. 넣는 방법은 말하지 않는다"
        }
        return json.objectNode().put("hasRoster", false).put("note", note + offerImport(role, context.output))
    }

    private fun askFirst(context: ToolContext): ObjectNode {
        if (context.viaScript) throw ToolFailure("근무표를 읽어도 되는지 사용자에게 먼저 물어야 합니다. 스크립트가 아니라 $NAME 를 바로 부르세요")
        fun button(label: String, type: ServerActionType) =
            ConfirmAction(label, context.output.mintAction(ServerActionSpec(type, label = label)), style = "primary")
        context.output.askAndWait(
            AssistantDutyAccess.QUESTION,
            yes = button("읽어도 돼요", ServerActionType.DUTY_ACCESS_ALLOW),
            no = button("안 할래요", ServerActionType.DUTY_ACCESS_DECLINE),
        )
        return json.objectNode().put("allowed", false).put("note", "읽어도 되는지 사용자에게 묻는 카드를 띄웠다")
    }

    private fun read(userId: Long, question: Question, context: ToolContext): ObjectNode {
        val roster = rosterFor(userId, question, context.now)
        val near = roster.near
        return json.objectNode().apply {
            put("from", question.from.toString())
            put("to", question.to.toString())
            roster.until?.let { put("rosterUntil", it.toString()) }
            near.currentShift()?.let { set<ObjectNode>("current", roster.views.shift(it)) }
            near.nextShift()?.let { set<ObjectNode>("next", roster.views.shift(it, withLeavingTime = true)) }
            // 스크립트는 받은 값으로 셈을 이어 간다. 근무를 넣지 않은 기간도 0 을 채워 같은 모양으로 준다
            if (roster.saysNothingAbout(question) && !context.viaScript) {
                putEmptyPeriod(userId, question, context.output)
            } else {
                putDuties(question, roster, context.output)
            }
            if (!context.viaScript) putPreviousAnswer(userId, context.now)
        }
    }

    private fun rosterFor(userId: Long, question: Question, now: LocalDateTime): Roster {
        fun calendar(from: LocalDate, to: LocalDate) = DutyCalendar(dutyReader.read(listOf(userId), from, to)[userId].orEmpty(), now)
        val today = now.toLocalDate()
        val nearFrom = today.minusDays(DutyCalendar.MARGIN_DAYS)
        val nearTo = today.plusDays(DutyCalendar.LOOK_AHEAD_DAYS + DutyCalendar.MARGIN_DAYS)
        val near = calendar(nearFrom, nearTo)
        val leadMinutes = wakeAlarmSettingsReader.read(listOf(userId))[userId]?.let { it.commuteMinutes + it.earlyMinutes }
        return Roster(
            today = today,
            near = near,
            asked = if (question.from >= nearFrom && question.to <= nearTo) near else calendar(question.from, question.to),
            until = near.lastDate?.takeIf { it < nearTo },
            views = DutyViews(now, leadMinutes),
        )
    }

    private fun ObjectNode.putDuties(question: Question, roster: Roster, output: ToolTurnOutput) {
        val asked = roster.asked
        val near = roster.near
        val views = roster.views
        val counts = DutyGroup.entries.associateWith { group -> asked.count(question.from, question.to) { it.kind in group.kinds } }
        putObject("counts").apply {
            counts.filter { (group, count) -> group.always || count.total > 0 }.forEach { (group, count) -> set<ObjectNode>(group.code, views.count(count, asked)) }
        }
        put("daysWithoutDuty", question.days - asked.count(question.from, question.to).total)
        if (asked[question.to]?.kind?.isOff == true) {
            asked.nextShift(after = question.to.atTime(LocalTime.MAX))?.let { set<ObjectNode>("nextAfterPeriod", views.shift(it)) }
        }
        val longOff = near.nextLongOff()
        if (longOff != null) {
            set<ObjectNode>("longOff", views.daysOff(longOff, near))
        } else {
            putNull("longOff")
            near.longestOff()?.let { set<ObjectNode>("longestOff", views.daysOff(it, near)) }
            if (question.asksLongOff) put("note", noLongOffNote(roster))
        }
        if (question.days <= MAX_LISTED_DAYS) {
            val withLeavingTime = question.days <= DAYS_WITH_LEAVING_TIME
            putArray("days").apply { question.dates().forEach { date -> asked[date]?.let { add(views.day(date, it, asked.shiftOn(date), withLeavingTime)) } } }
        }
        draw(question, counts, longOff, roster, output)
        output.suggest(nextQuestions(question, counts))
    }

    /** 물은 기간에 넣은 근무가 하나도 없다 */
    private fun ObjectNode.putEmptyPeriod(userId: Long, question: Question, output: ToolTurnOutput) {
        val role = roleOf(userId)
        // 며칠만 비었는데 그 달 근무표가 없다고 하지 않는다
        val emptyMonth = question.month?.takeIf { !question.asksLongOff && hasNoDuties(userId, it) }
        val whenText = when {
            question.asksLongOff -> "오늘 뒤로는"
            emptyMonth != null -> "${emptyMonth.monthValue}월"
            question.days == 1 -> "그날은"
            else -> "그 기간에는"
        }
        val hint = if (role == DutySpaceRole.NURSE && (question.asksLongOff || emptyMonth != null)) ". $IMPORT_HINT" else ""
        put("daysWithDuty", 0)
        put("note", "$whenText 근무표가 아직 없다고 한다$hint" + offerImport(role, output))
    }

    private fun ObjectNode.putPreviousAnswer(userId: Long, now: LocalDateTime) {
        val previous = previousAnswerReader.read(userId, now) ?: return
        putObject("previousAnswer").apply {
            put("question", previous.question)
            put("answer", previous.answer)
            previous.widgetInputs?.let { put("widgetInputs", it) }
        }
    }

    private fun draw(question: Question, counts: Map<DutyGroup, DutyCount>, longOff: DaysOff?, roster: Roster, output: ToolTurnOutput) {
        if (question.asksLongOff) {
            longOff?.let { output.showIfRoom(DutyWidgets.daysOff(it, roster.near::get, roster.today)) }
            return
        }
        val group = question.group ?: return
        val month = question.month?.takeIf { question.isWholeMonth } ?: return
        val count = counts.getValue(group)
        if (count.total > 0) output.showIfRoom(DutyWidgets.month(month, group.code, group.label, count, roster.today))
    }

    /** 간호사에게는 근무표를 넣는 버튼을 띄운다. 모델이 말로 되풀이하지 않게 띄웠다고 알려 준다 */
    private fun offerImport(role: DutySpaceRole?, output: ToolTurnOutput): String =
        if (role == DutySpaceRole.NURSE && output.showIfRoom(DutyWidgets.importDuties())) ". 넣는 버튼은 화면에 띄웠다" else ""

    /** 그림은 덤이라 자리가 없으면 띄우지 않고 숫자만 준다 */
    private fun ToolTurnOutput.showIfRoom(part: ServerWidget): Boolean {
        if (!hasRoomForWidget) return false
        emitWidget(part.widget, part.fallbackText)
        return true
    }

    private fun nextQuestions(question: Question, counts: Map<DutyGroup, DutyCount>) = when {
        question.asksLongOff -> listOf(AssistantSuggestions.NIGHTS)
        question.group == null -> listOf(AssistantSuggestions.NIGHTS, AssistantSuggestions.LONG_OFF)
        counts.getValue(question.group).total == 0 -> listOf(AssistantSuggestions.LONG_OFF)
        else -> listOf(AssistantSuggestions.LONG_OFF, AssistantSuggestions.TOMORROW)
    }

    private fun noLongOffNote(roster: Roster): String {
        val until = roster.until?.takeIf { it < roster.today.plusDays(DutyCalendar.LOOK_AHEAD_DAYS) }
        val range = if (until == null) "앞으로 ${DutyCalendar.LOOK_AHEAD_DAYS}일 안에는" else "지금 넣은 근무표(${until}까지)에는"
        return "$range ${DutyCalendar.LONG_OFF_DAYS}일 이상 이어 쉬는 때가 없다고 하고, 가장 길게 쉬는 때를 알려 준다"
    }

    private fun roleOf(userId: Long): DutySpaceRole? = dutySpaceRoleReader.read(listOf(userId))[userId]

    private fun hasNoDuties(userId: Long, month: YearMonth): Boolean =
        dutyReader.read(listOf(userId), month.atDay(1), month.atEndOfMonth())[userId].isNullOrEmpty()

    /** 답하는 데 쓰는 근무표 */
    private class Roster(
        val today: LocalDate,
        /** 오늘 앞뒤. 지금 근무, 다음 근무, 긴 오프는 언제를 물었든 여기서 찾는다 */
        val near: DutyCalendar,
        /** 물은 기간 */
        val asked: DutyCalendar,
        /** 근무를 넣은 마지막 날. [near] 뒤까지 넣었으면 null */
        val until: LocalDate?,
        val views: DutyViews,
    ) {
        fun saysNothingAbout(question: Question): Boolean = when {
            question.asksLongOff -> near.lastDate == null || near.lastDate < today
            else -> asked.count(question.from, question.to).total == 0
        }
    }

    /** 모델이 물은 것 ([to] 도 들어간다) */
    private class Question(val from: LocalDate, val to: LocalDate, show: String?) {
        val days: Int = ChronoUnit.DAYS.between(from, to).toInt() + 1

        /** 한 달 안이면 그 달 */
        val month: YearMonth? = YearMonth.from(from).takeIf { it == YearMonth.from(to) }
        val isWholeMonth: Boolean = month?.lengthOfMonth() == days
        val asksLongOff: Boolean = show == LONG_OFF

        /** 달력에 칠해 보일 근무 */
        val group: DutyGroup? = show?.let { DutyGroup.of(it) }

        fun dates(): Sequence<LocalDate> = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }

        companion object {
            private const val MAX_DAYS = 366
            private val YEARS = 2000..2100

            fun of(args: ToolArgs, today: LocalDate): Question {
                val from = args.date("from")
                val to = args.date("to")
                val show = args.string("show", 20)
                if (show != null && show !in SHOWS) throw ToolFailure("show 는 ${SHOWS.joinToString()} 중 하나입니다")
                val month = YearMonth.from(from ?: to ?: today)
                val question = Question(from ?: month.atDay(1), to ?: month.atEndOfMonth(), show)
                if (question.from > question.to) throw ToolFailure("from 은 to 보다 늦을 수 없습니다")
                if (question.days > MAX_DAYS) throw ToolFailure("한 번에 ${MAX_DAYS}일까지 볼 수 있습니다")
                if (question.from.year !in YEARS || question.to.year !in YEARS) throw ToolFailure("${YEARS.first}년부터 ${YEARS.last}년까지 볼 수 있습니다")
                return question
            }
        }
    }

    companion object {
        const val NAME = "get_my_duties"
        private const val LONG_OFF = "long_off"
        private val SHOWS = DutyGroup.entries.map { it.code } + LONG_OFF
        private const val IMPORT_HINT = "사진 한 장이면 채우고 바로 세어드린다고 한다"
        private const val MAX_LISTED_DAYS = 62

        /** 며칠만 물었을 때만 집에서 나설 시각을 날마다 적는다 */
        private const val DAYS_WITH_LEAVING_TIME = 7

        /** 다음 대화에는 읽은 결과와 답 대신 이 말을 남긴다 */
        const val RESULT_IN_HISTORY =
            """{"note":"이때 본 근무표와 답은 대화에 남기지 않는다. 이어서 묻는 말이면 $NAME 를 다시 부른다. 이 답도 previousAnswer 로 함께 온다"}"""
        const val ANSWER_IN_HISTORY = "(근무표를 보고 답했다)"
    }
}
