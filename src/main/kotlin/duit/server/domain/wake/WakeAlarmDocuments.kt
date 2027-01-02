package duit.server.domain.wake

import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.sync.entity.SyncValue
import duit.server.domain.sync.entity.requireAppName
import duit.server.domain.sync.service.SyncDocumentType
import duit.server.domain.sync.service.SyncKeys
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** 근무에 맞춘 기상 알람. 울리는 것은 폰이고, 태블릿에서 고친 것이 폰에 닿도록 계정에 둔다 */
@Configuration
class WakeAlarmDocuments {

    @Bean
    fun wakeAlarmSettings() = SyncDocumentType(SETTINGS, WakeAlarmSettings::class.java, SyncKeys::isOnly)

    @Bean
    fun wakeAlarmDays() = SyncDocumentType(DAYS, WakeAlarmDay::class.java, SyncKeys::isDate)

    companion object {
        const val SETTINGS = "wakeAlarmSettings"
        const val DAYS = "wakeAlarmDays"
    }
}

/** 일어날 시각을 근무 시작에서 거꾸로 세는 데 쓰는 값과, 어떻게 깨울지 */
data class WakeAlarmSettings(
    /** 씻고 먹고 나가기까지 */
    val prepareMinutes: Int = 60,

    /** 집에서 병원까지 */
    val commuteMinutes: Int = 40,

    /** 인계 준비로 먼저 가는 시간 */
    val earlyMinutes: Int = 0,

    val dayOn: Boolean = true,

    /** 데이 기상을 앞당기거나(-) 늦춘(+) 시간 */
    val dayAdjustMinutes: Int = 0,

    val eveningOn: Boolean = false,

    /** 이브닝 날에 일어나는 시각 (0시부터 센 분). 근무 시작과 상관없이 늘 같다 */
    val eveningWakeMinute: Int = 600,

    /** 나이트 전 낮잠과 나이트 뒤의 알람 중 하나라도 켜 두었는지 */
    val nightOn: Boolean = true,

    /** 나이트 전 낮잠에서 깨우기. `nightOn` 이 꺼져 있으면 울리지 않는다 */
    val napOn: Boolean = true,

    /** 나이트 뒤에 깨우기. `nightOn` 이 꺼져 있으면 울리지 않는다 */
    val afterNightOn: Boolean = true,

    /** 나이트 전 낮잠에서 깨는 시각을 앞당기거나 늦춘 시간 */
    val nightAdjustMinutes: Int = 0,

    /** 나이트가 끝나고 이만큼 지나면 깨운다 */
    val afterNightMinutes: Int = 420,

    val educationOn: Boolean = true,
    val educationAdjustMinutes: Int = 0,

    /** 끄지 않으면 다시 울리는 횟수 */
    val backupCount: Int = 2,

    /** 다시 울리기까지의 간격 */
    val backupMinutes: Int = 5,

    /** 끄려면 무언가 해야 하는 날 (위험한 날만, 일찍 나갈 때, 고른 날만) */
    val missionDays: String? = null,

    /** 알람을 끄는 방법 */
    val mission: String? = null,

    /** 물건 찍기로 끌 때 찍는 것. 바코드는 폰에만 둔다 */
    val missionItem: String? = null,

    /** 끄고 5분 뒤에 한 번 더 묻는다 */
    val asksAgain: Boolean = true,

    /** 소리보다 진동을 먼저 3분 울린다 */
    val vibratesFirst: Boolean = false,

    /** 같은 날 같은 근무인 사람과 일어났는지 서로 본다 */
    val wakesTogether: Boolean = true,

    /** 자기 전에 배터리와 권한을 한 번 살핀다 */
    val checksEvening: Boolean = true,

    /** 폰이 답이 없을 때 태블릿이 대신 울린다 */
    val ringsOnTablet: Boolean = false,
) : SyncValue {

    override fun requireValid() {
        requireIn("prepareMinutes", prepareMinutes, 0..MAX_MINUTES)
        requireIn("commuteMinutes", commuteMinutes, 0..MAX_MINUTES)
        requireIn("earlyMinutes", earlyMinutes, 0..MAX_MINUTES)
        requireIn("dayAdjustMinutes", dayAdjustMinutes, -MAX_MINUTES..MAX_MINUTES)
        requireIn("eveningWakeMinute", eveningWakeMinute, 0 until MINUTES_PER_DAY)
        requireIn("nightAdjustMinutes", nightAdjustMinutes, -MAX_MINUTES..MAX_MINUTES)
        requireIn("afterNightMinutes", afterNightMinutes, 0 until MINUTES_PER_DAY)
        requireIn("educationAdjustMinutes", educationAdjustMinutes, -MAX_MINUTES..MAX_MINUTES)
        requireIn("backupCount", backupCount, 0..MAX_BACKUPS)
        requireIn("backupMinutes", backupMinutes, 1..MAX_BACKUP_MINUTES)
        requireAppName("missionDays", missionDays)
        requireAppName("mission", mission)
        requireAppName("missionItem", missionItem)
    }

    /** 이 근무에 맞춘 알람을 켜 두었는지 */
    fun ringsFor(duty: DutyKind): Boolean = when (duty) {
        DutyKind.DAY -> dayOn
        DutyKind.EVENING -> eveningOn
        DutyKind.NIGHT -> nightOn && napOn
        DutyKind.EDUCATION -> educationOn
        DutyKind.OFF, DutyKind.LEAVE, DutyKind.CALL, DutyKind.UNKNOWN -> false
    }

    fun ringsAfterNight(): Boolean = nightOn && afterNightOn

    private fun requireIn(field: String, value: Int, range: IntRange) =
        require(value in range) { "$field 는 ${range.first}~${range.last}이어야 합니다" }

    companion object {
        private const val MINUTES_PER_DAY = 24 * 60

        /** 앱이 고르게 하는 폭(2시간)보다 넉넉하다 */
        private const val MAX_MINUTES = 6 * 60

        /** 앱은 5번, 15분까지 고르게 한다 */
        private const val MAX_BACKUPS = 10
        private const val MAX_BACKUP_MINUTES = 60
    }
}

/** 그날만 다르게 한 알람. 근무한 날에 붙는다 */
data class WakeAlarmDay(
    /** 근무하러 일어나는 알람 */
    val skipsWake: Boolean = false,

    /** 나이트 전 낮잠에서 깨는 알람 */
    val skipsNap: Boolean = false,

    /** 나이트 뒤에 깨는 알람 */
    val skipsAfterNight: Boolean = false,

    /** 끄려면 무언가 해야 하는 날인지 그날만 따로 정한 것. 정하지 않았으면 null 이고 `missionDays` 를 따른다 */
    val usesMission: Boolean? = null,
) : SyncValue {
    override fun requireValid() = Unit
}
