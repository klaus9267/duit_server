package duit.server.domain.job.reading

import duit.server.domain.job.entity.JobShiftTime

internal const val DAY_MINUTES = 24 * 60

/**
 * 공고에 적힌 하루 근무 한 토막. [name] 은 공고가 부르는 이름(`데이`, `월–금`)이고 시간만 적었으면 빈 글이다.
 * [start]·[end] 는 자정부터의 분이고, 다음 날 끝나면 [end] 가 1440을 넘는다.
 */
internal data class ShiftHours(val name: String, val start: Int, val end: Int) {

    val minutes: Int get() = end - start

    val time: JobShiftTime
        get() {
            when (name) {
                "데이" -> return JobShiftTime.DAY
                "이브닝" -> return JobShiftTime.EVENING
                "나이트", "야간" -> return JobShiftTime.NIGHT
            }
            val middle = (start + end) / 2 % DAY_MINUTES
            return when {
                middle >= 5 * 60 && middle < 16 * 60 -> JobShiftTime.DAY
                middle >= 16 * 60 && middle < 21 * 60 + 30 -> JobShiftTime.EVENING
                else -> JobShiftTime.NIGHT
            }
        }

    /** 저녁부터 밤까지 이어 일하는 "EN" 은 근무 둘이다 */
    val times: Set<JobShiftTime>
        get() = if (name == "EN") setOf(JobShiftTime.EVENING, JobShiftTime.NIGHT) else setOf(time)

    val isWeekend: Boolean get() = name in weekendNames

    /** [name] 이 어느 요일의 시간인지 말하는지 (`월–금`) */
    val isWeekdays: Boolean get() = isWeekend || name == "평일" || name.endsWith("요일") || weekdaySpan.found(name)

    companion object {
        private val weekendNames = setOf("토요일", "일요일", "주말", "토·일", "토–일")
        private val weekdaySpan = appRegex("^[월화수목금토일]([–·][월화수목금토일])+$")

        /** 병동의 근무 이름 */
        val WARD_NAMES = setOf("데이", "이브닝", "나이트")
    }
}

/** 근무를 도는 방식 */
internal enum class ShiftPattern(
    /** 하루 근무 시간이 두 가지 이상인지 */
    val takesTurns: Boolean = false,
    val hasNights: Boolean = false,
    /** "상근" 처럼 시간을 보아야 더 알 수 있는지 */
    val saysLess: Boolean = false,
) {
    THREE(takesTurns = true, hasNights = true),
    TWO(takesTurns = true, hasNights = true),
    DAY_EVENING(takesTurns = true),
    EVENING_NIGHT(takesTurns = true, hasNights = true),
    DAY_NIGHT(takesTurns = true, hasNights = true),

    /** 데이·이브닝·나이트가 다 있지만 셋을 돈다고는 하지 않는다 */
    ALL_SHIFTS(takesTurns = true, hasNights = true),
    DAY,
    EVENING,
    NIGHT(hasNights = true),
    ROTATING,
    DAYTIME(saysLess = true),
    REGULAR(saysLess = true),
    ;

    /** 이 방식으로 일하는 자리의 근무. "교대" 는 어느 근무를 도는지 말하지 않아 적힌 시간 [drawn] 으로 본다 */
    fun times(drawn: Set<JobShiftTime>): Set<JobShiftTime>? = when (this) {
        THREE, ALL_SHIFTS -> setOf(JobShiftTime.DAY, JobShiftTime.EVENING, JobShiftTime.NIGHT)
        TWO, DAY_NIGHT -> setOf(JobShiftTime.DAY, JobShiftTime.NIGHT)
        DAY_EVENING -> setOf(JobShiftTime.DAY, JobShiftTime.EVENING)
        EVENING_NIGHT -> setOf(JobShiftTime.EVENING, JobShiftTime.NIGHT)
        DAY, DAYTIME, REGULAR -> setOf(JobShiftTime.DAY)
        EVENING -> setOf(JobShiftTime.EVENING)
        NIGHT -> setOf(JobShiftTime.NIGHT)
        ROTATING -> drawn.takeIf { it.size > 1 }
    }
}
