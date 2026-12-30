package duit.server.domain.holiday.dto

import duit.server.domain.holiday.entity.Holiday
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDate

data class HolidayResponse(
    val date: LocalDate,

    @field:Schema(example = "설날")
    val name: String,
) {
    companion object {
        fun from(holiday: Holiday) = HolidayResponse(date = holiday.holidayDate, name = holiday.name)
    }
}
