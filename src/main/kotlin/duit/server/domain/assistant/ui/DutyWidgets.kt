package duit.server.domain.assistant.ui

import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.service.DaysOff
import duit.server.domain.duty.service.DutyCount
import java.time.LocalDate
import java.time.YearMonth

/**
 * 근무표를 읽고 서버가 만드는 위젯. 모델이 부르는 render_widget 으로는 만들 수 없다.
 *
 * 앱은 달력에서 쓰는 글자와 색으로 그린다. 아직 이 노드를 모르는 앱은 [ServerWidget.fallbackText] 를 보인다.
 * 물은 때의 근무표로 만들어 두므로 나중에 근무가 바뀌어도 지난 답은 그대로다
 */
object DutyWidgets {
    private val factory = JsonNodeFactory.instance

    /** 한 달 달력에 [label] 근무를 끝난 날과 남은 날로 나눠 칠한다 */
    fun month(month: YearMonth, kind: String, label: String, count: DutyCount, today: LocalDate): ServerWidget {
        val title = "${month.monthValue}월 $label"
        val root = factory.objectNode().apply {
            put("type", "duty_month")
            put("month", month.toString())
            put("kind", kind)
            put("today", today.toString())
            putArray("finished").addDates(count.finished)
            putArray("left").addDates(count.left)
        }
        val dates = (count.finished + count.left).joinToString(", ") { it.dayOfMonth.toString() }
        return ServerWidget(WidgetDocument.of(title, root), "$title ${count.total}번: ${dates}일")
    }

    /** 쉬는 날들과 그 앞뒤 근무를 한 줄로 늘어놓는다 */
    fun daysOff(off: DaysOff, dutyOn: (LocalDate) -> DutyTypeDetail?, today: LocalDate): ServerWidget {
        val title = "${off.days}일 쉬어요"
        val root = factory.objectNode().apply {
            put("type", "days_off")
            put("from", off.from.toString())
            put("to", off.to.toString())
            put("days", off.days)
            put("today", today.toString())
            val strip = putArray("strip")
            generateSequence(off.from.minusDays(1)) { it.plusDays(1) }
                .takeWhile { it <= off.to.plusDays(1) }
                .forEach { date ->
                    dutyOn(date)?.let { strip.addObject().put("date", date.toString()).put("letter", it.letter).put("kind", it.kind.name) }
                }
        }
        return ServerWidget(WidgetDocument.of(title, root), "${korean(off.from)}부터 ${korean(off.to)}까지 $title")
    }

    /** 근무표를 넣는 화면으로 가는 버튼 */
    fun importDuties() = ServerWidget(
        WidgetDocument.of(title = null, root = factory.objectNode().put("type", "duty_import")),
        "근무표 사진 한 장으로 넣을 수 있어요",
    )

    private fun ArrayNode.addDates(dates: List<LocalDate>) = dates.forEach { add(it.toString()) }

    private fun korean(date: LocalDate) = "${date.monthValue}월 ${date.dayOfMonth}일"
}

data class ServerWidget(val widget: ObjectNode, val fallbackText: String)
