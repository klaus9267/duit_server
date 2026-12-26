package duit.server.migration

import duit.server.domain.holiday.repository.HolidayRepository
import duit.server.support.MySqlIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.DayOfWeek

@DisplayName("공휴일 (MySQL) — V29 에 넣어 둔 날")
class HolidaySeedMigrationTest : MySqlIntegrationTestSupport() {

    @Autowired
    private lateinit var holidayRepository: HolidayRepository

    @Test
    fun `2025년부터 2027년까지 들어 있고 대체공휴일은 모두 평일이다`() {
        val holidays = holidayRepository.findAllByOrderByHolidayDate()

        assertThat(holidays.groupingBy { it.holidayDate.year }.eachCount()).isEqualTo(mapOf(2025 to 19, 2026 to 22, 2027 to 24))
        assertThat(holidays.filter { it.name == "대체공휴일" }).isNotEmpty()
            .noneMatch { it.holidayDate.dayOfWeek in listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }
    }
}
