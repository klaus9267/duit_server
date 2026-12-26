package duit.server.domain.holiday.service

import duit.server.domain.common.extensions.findByIdOrThrow
import duit.server.domain.holiday.dto.HolidayRequest
import duit.server.domain.holiday.dto.HolidayResponse
import duit.server.domain.holiday.entity.Holiday
import duit.server.domain.holiday.repository.HolidayRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Service
@Transactional(readOnly = true)
class HolidayService(
    private val holidayRepository: HolidayRepository,
) {

    fun getHolidays(): List<HolidayResponse> =
        holidayRepository.findAllByOrderByHolidayDate().map(HolidayResponse::from)

    /** 그날이 이미 있으면 이름을 바꾼다 */
    @Transactional
    fun save(date: LocalDate, request: HolidayRequest): HolidayResponse =
        HolidayResponse.from(holidayRepository.save(Holiday(date, request.name.trim())))

    @Transactional
    fun delete(date: LocalDate) = holidayRepository.delete(holidayRepository.findByIdOrThrow(date))
}
