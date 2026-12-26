package duit.server.domain.duty.service

import duit.server.domain.duty.entity.DutyDayDetail.Companion.MINUTES_PER_DAY
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutySharing
import duit.server.domain.duty.entity.DutyStatus
import duit.server.domain.duty.entity.DutyTypeDetail
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoField

/**
 * 근무를 남에게 보여 줄 모양으로 바꾼다. 남에게 나가는 근무는 모두 여기를 거치고, 보여 주기로 하지 않은 것은 여기서 빠진다.
 *
 * - 쉬는 날은 오프인지 휴가인지만 준다. 병가나 수면휴가 같은 이름은 주지 않는다
 * - 연장근무, 식사, 희망 오프, 불려 나간 시간은 읽지도 않는다
 */
@Component
class SharedDutyReader(
    private val dutyReader: DutyReader,
) {

    /** @return [accesses] 의 회원마다 보이는 것. 보이는 것이 없어도 빈 값으로 준다 */
    fun read(accesses: Collection<DutyAccess>, from: LocalDate, to: LocalDate): Map<Long, SharedDuties> {
        val readable = accesses.filter { it.shares.duty || it.shares.daysOff || it.shares.sleep }
        // 나이트 다음 날은 오후부터 비므로 하루 앞부터 읽는다
        val duties = dutyReader.read(readable.map { it.ownerId }, from.minusDays(1), to)
        return accesses.associate { access ->
            access.ownerId to share(duties[access.ownerId].orEmpty(), access.shares, maxOf(from, access.visibleFrom), to)
        }
    }

    /** 상태를 보여 주기로 한 사람만 넘긴다 */
    fun readStatuses(ownerIds: Collection<Long>, now: LocalDateTime): Map<Long, DutyStatus> {
        val today = now.toLocalDate()
        val duties = dutyReader.read(ownerIds, today.minusDays(1), today)
        return ownerIds.associateWith { statusOf(duties[it].orEmpty(), today, now.get(ChronoField.MINUTE_OF_DAY)) }
    }

    /** 이미 읽은 근무를 남에게 보여 줄 모양으로 바꾼다 */
    fun share(duties: Map<LocalDate, DutyTypeDetail>, shares: DutySharing, from: LocalDate, to: LocalDate): SharedDuties {
        if (duties.isEmpty() || from > to) return SharedDuties()
        val days = from.datesUntil(to.plusDays(1)).toList()
        val sleeps = days.mapNotNull { date -> sleepOn(date, duties)?.let { date to it } }.toMap()
        return SharedDuties(
            duties = days.mapNotNull { date -> duties[date]?.sharedWith(shares, freeFromMinute = sleeps[date]?.endMinute)?.let { it to date } }
                .groupBy({ it.first }, { it.second }),
            sleeps = if (shares.sleep) sleeps.entries.groupBy({ it.value }, { it.key }) else emptyMap(),
        )
    }

    private fun DutyTypeDetail.sharedWith(shares: DutySharing, freeFromMinute: Int?): SharedDuty? = when {
        isOff && shares.daysOff -> SharedDuty(kind, partial = leaveQuarters in 1..3, freeFromMinute = freeFromMinute)
        !isOff && shares.duty -> SharedDuty(kind, letter, name, startMinute, endMinute)
        else -> null
    }

    private fun sleepOn(date: LocalDate, duties: Map<LocalDate, DutyTypeDetail>): SleepTime? =
        hoursAround(date, duties).firstNotNullOfOrNull { it.sleep?.takeIf { sleep -> sleep.startMinute in 0 until MINUTES_PER_DAY } }

    private fun statusOf(duties: Map<LocalDate, DutyTypeDetail>, today: LocalDate, minute: Int): DutyStatus {
        val hours = hoursAround(today, duties)
        val current = hours.find { minute in it }
        val todayDuty = duties[today]
        val todayHours = todayDuty?.hoursSeen(daysLater = 0)
        return when {
            current != null -> if (current.kind == DutyKind.CALL) DutyStatus.ON_CALL else DutyStatus.WORKING
            hours.any { it.sleep?.contains(minute) == true } -> DutyStatus.SLEEPING
            todayDuty == null -> DutyStatus.UNKNOWN
            todayDuty.isOff || todayDuty.kind == DutyKind.CALL -> DutyStatus.DAY_OFF
            todayHours == null -> DutyStatus.UNKNOWN
            minute < todayHours.start -> DutyStatus.BEFORE_WORK
            else -> DutyStatus.AFTER_WORK
        }
    }

    /** 그날에 걸치는 근무 시간: 전날 시작해 자정을 넘긴 것과 그날 시작한 것 */
    private fun hoursAround(date: LocalDate, duties: Map<LocalDate, DutyTypeDetail>): List<DutyHours> =
        listOfNotNull(duties[date.minusDays(1)]?.hoursSeen(daysLater = 1), duties[date]?.hoursSeen(daysLater = 0))

    private val DutyTypeDetail.isOff: Boolean
        get() = kind == DutyKind.OFF || kind == DutyKind.LEAVE

    private fun DutyTypeDetail.hoursSeen(daysLater: Int): DutyHours? {
        if (isOff) return null
        val start = startMinute ?: return null
        val end = endMinute ?: return null
        val shift = daysLater * MINUTES_PER_DAY
        return DutyHours(kind, start - shift, (if (end > start) end else end + MINUTES_PER_DAY) - shift)
    }

    /** 보는 날의 0시를 0 으로 센 근무 시간. 전날 시작한 근무는 시작이 0 보다 작다 */
    private class DutyHours(val kind: DutyKind, val start: Int, val end: Int) {
        val sleep: SleepTime? = if (kind == DutyKind.NIGHT) SleepTime(end, end + SLEEP_MINUTES) else null

        operator fun contains(minute: Int): Boolean = minute in start until end
    }

    companion object {
        /** 나이트를 마치고 자는 시간. 7시에 퇴근하면 14시까지다 */
        const val SLEEP_MINUTES = 7 * 60
    }
}

/** 누구의 근무를 어디까지 볼 수 있는지 */
data class DutyAccess(
    val ownerId: Long,
    val shares: DutySharing,
    /** 이날부터 보인다 */
    val visibleFrom: LocalDate = LocalDate.MIN,
)

/** 한 사람이 보여 주는 근무. 같은 것끼리 날짜를 묶는다 */
data class SharedDuties(
    val duties: Map<SharedDuty, List<LocalDate>> = emptyMap(),
    val sleeps: Map<SleepTime, List<LocalDate>> = emptyMap(),
)

/** 남에게 보이는 하루. 쉬는 날이면 글자와 이름, 시각이 없다 */
data class SharedDuty(
    val kind: DutyKind,
    val letter: String? = null,
    val name: String? = null,
    val startMinute: Int? = null,
    val endMinute: Int? = null,

    /** 반차처럼 하루의 일부만 쉰다 */
    val partial: Boolean = false,

    /** 쉬는 날인데 전날 나이트를 마치고 자느라 이 시각부터 빈다. 아침부터 비면 null */
    val freeFromMinute: Int? = null,
)

data class SleepTime(val startMinute: Int, val endMinute: Int) {
    operator fun contains(minute: Int): Boolean = minute in startMinute until endMinute
}
