package duit.server.domain.wake

import duit.server.domain.duty.entity.DutyKind
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("WakeAlarmSettings - 알람을 켜 둔 근무")
class WakeAlarmSettingsTest {

    @Test
    fun `따로 고르지 않으면 이브닝을 뺀 근무에 울린다`() {
        assertThat(ringing(WakeAlarmSettings())).containsExactly(DutyKind.DAY, DutyKind.NIGHT, DutyKind.EDUCATION)
    }

    @Test
    fun `켠 근무에만 울리고, 쉬는 날과 콜에는 울리지 않는다`() {
        assertThat(ringing(WakeAlarmSettings(dayOn = false, eveningOn = true, nightOn = false, educationOn = false))).containsExactly(DutyKind.EVENING)
    }

    private fun ringing(settings: WakeAlarmSettings) = DutyKind.entries.filter(settings::ringsFor)
}
