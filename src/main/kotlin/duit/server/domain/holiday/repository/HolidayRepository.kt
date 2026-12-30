package duit.server.domain.holiday.repository

import duit.server.domain.holiday.entity.Holiday
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDate

interface HolidayRepository : JpaRepository<Holiday, LocalDate> {
    fun findAllByOrderByHolidayDate(): List<Holiday>
}
