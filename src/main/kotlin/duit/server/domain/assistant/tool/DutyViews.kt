package duit.server.domain.assistant.tool

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.service.DaysOff
import duit.server.domain.duty.service.DutyCalendar
import duit.server.domain.duty.service.DutyCount
import duit.server.domain.duty.service.DutyShift
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 내 근무를 모델에게 줄 JSON 으로 만든다. 근무 종류와 시각만 담는다.
 *
 * 쉬는 날은 오프인지 휴가인지만 준다. 휴가 이름, 연장근무, 식사, 희망 오프, 불려 나간 시간은 모델에게 보내지 않는다.
 *
 * @property leadMinutes 근무를 시작하기 얼마 전에 집에서 나서는지. 알람 설정을 저장한 적이 없으면 null
 */
internal class DutyViews(private val now: LocalDateTime, private val leadMinutes: Int?) {
    private val today = now.toLocalDate()

    fun count(count: DutyCount, calendar: DutyCalendar): ObjectNode = json.objectNode().apply {
        put("total", count.total)
        put("finished", count.finished.size)
        put("left", count.left.size)
        count.left.firstOrNull()?.let { first ->
            put("nextLeft", first.toString())
            if (calendar.currentShift()?.date == first) put("inProgress", true)
        }
    }

    fun shift(shift: DutyShift, withLeavingTime: Boolean = false): ObjectNode = json.objectNode().apply {
        put("date", shift.date.toString())
        put("weekday", weekday(shift.date))
        put("inDays", ChronoUnit.DAYS.between(today, shift.date))
        putDuty(shift.duty)
        if (withLeavingTime) putLeavingTime(shift)
    }

    fun day(date: LocalDate, duty: DutyTypeDetail, shift: DutyShift?, withLeavingTime: Boolean): ObjectNode = json.objectNode().apply {
        put("date", date.toString())
        put("weekday", weekday(date))
        putDuty(duty)
        if (withLeavingTime && shift != null) putLeavingTime(shift)
    }

    fun daysOff(off: DaysOff, calendar: DutyCalendar): ObjectNode = json.objectNode().apply {
        put("from", off.from.toString())
        put("to", off.to.toString())
        put("days", off.days)
        if (off.from <= today) {
            put("ongoing", true)
            put("daysLeft", off.daysLeft(today))
        } else {
            put("startsInDays", ChronoUnit.DAYS.between(today, off.from))
        }
        if (off.from >= today && calendar[off.from.minusDays(1)]?.kind == DutyKind.NIGHT) {
            put("note", "${off.from.dayOfMonth}일은 나이트 뒤 회복일이라 온전히 쉬는 건 ${off.days - 1}일이에요")
        }
        calendar.shiftOn(off.to.plusDays(1))?.let { set<ObjectNode>("dutyAfter", shift(it)) }
    }

    private fun ObjectNode.putDuty(duty: DutyTypeDetail) {
        put("kind", DutyGroup.of(duty.kind)?.code ?: "other")
        put("duty", nameForModel(duty))
        if (duty.kind.isOff) return
        val start = duty.startMinute ?: return
        val end = duty.endMinute ?: return
        put("start", timeOf(start))
        put("end", timeOf(end))
        if (end <= start) put("endsNextDay", true)
    }

    /** 아직 시작하지 않은 근무에만 적는다 */
    private fun ObjectNode.putLeavingTime(shift: DutyShift) {
        val startsAt = shift.startsAt?.takeIf { it > now } ?: return
        val leaveAt = startsAt.minusMinutes((leadMinutes ?: return).toLong())
        put("leaveHomeAt", (if (leaveAt.toLocalDate() < shift.date) "전날 " else "") + leaveAt.format(TIME))
    }

    private fun nameForModel(duty: DutyTypeDetail) = when (duty.kind) {
        DutyKind.OFF -> "오프"
        DutyKind.LEAVE -> if (duty.leaveQuarters in 1..3) "하루의 일부만 쉬는 휴가" else "휴가"
        DutyKind.UNKNOWN -> "뜻을 정하지 않은 근무"
        else -> duty.name
    }

    private fun weekday(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)

    private fun timeOf(minute: Int) = LocalTime.MIDNIGHT.plusMinutes(minute.toLong()).format(TIME)

    companion object {
        private val json = JsonNodeFactory.instance
        private val TIME = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/** 모델과 이야기할 때의 근무 묶음. 병동마다 이름을 바꾼 근무도 뜻이 같으면 함께 센다 */
internal enum class DutyGroup(
    val code: String,
    val label: String,
    val kinds: Set<DutyKind>,
    /** 한 번도 없어도 0 이라고 알려 준다 */
    val always: Boolean = true,
) {
    NIGHT("night", "나이트", setOf(DutyKind.NIGHT)),
    DAY("day", "데이", setOf(DutyKind.DAY)),
    EVENING("evening", "이브닝", setOf(DutyKind.EVENING)),
    OFF("off", "오프", setOf(DutyKind.OFF, DutyKind.LEAVE)),
    EDUCATION("education", "교육", setOf(DutyKind.EDUCATION), always = false),
    CALL("call", "온콜", setOf(DutyKind.CALL), always = false);

    companion object {
        fun of(code: String): DutyGroup? = entries.find { it.code == code }

        fun of(kind: DutyKind): DutyGroup? = entries.find { kind in it.kinds }
    }
}
