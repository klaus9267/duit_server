package duit.server.domain.volunteer.entity

import java.time.LocalTime

/** 활동 시간대. 저장할 때는 오전·오후·저녁 순서의 "1"/"0" 세 글자로 둔다 ([TimeSlot.mask]) */
enum class TimeSlot(val displayName: String, private val from: Int, private val until: Int) {
    MORNING("오전", 6, 12),
    AFTERNOON("오후", 12, 18),
    EVENING("저녁", 18, 24);

    companion object {
        /** 활동 시간이 걸치는 시간대. 끝 시각이 시작보다 이르거나 같으면 시작 시각만 본다 */
        fun overlapping(start: LocalTime, end: LocalTime?): Set<TimeSlot> {
            val startHour = start.hour + start.minute / 60.0
            val endHour = end?.takeIf { it > start }?.let { it.hour + it.minute / 60.0 } ?: (startHour + 0.01)
            return entries.filterTo(mutableSetOf()) { startHour < it.until && endHour > it.from }
                .ifEmpty { mutableSetOf(MORNING) }
        }

        fun mask(slots: Set<TimeSlot>): String = entries.joinToString("") { if (it in slots) "1" else "0" }

        fun parse(mask: String?): Set<TimeSlot> =
            mask?.let { m -> entries.filterIndexedTo(mutableSetOf()) { i, _ -> m.getOrNull(i) == '1' } } ?: emptySet()
    }
}
