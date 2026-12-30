package duit.server.domain.holiday.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.holiday.dto.HolidayRequest
import duit.server.domain.holiday.dto.HolidayResponse
import duit.server.domain.holiday.service.HolidayService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate

@RestController
@RequestMapping("api/v1/admin/holidays")
@Tag(name = "Admin Holiday", description = "공휴일 관리 (관리자·운영 도구 API 키)")
class AdminHolidayController(
    private val holidayService: HolidayService,
) {

    @PutMapping("/{date}")
    @Operation(summary = "공휴일 추가·수정", description = "그날이 이미 있으면 이름을 바꾼다. 앱은 다음에 목록을 받을 때 따라온다")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun saveHoliday(@PathVariable date: LocalDate, @Valid @RequestBody request: HolidayRequest): HolidayResponse =
        holidayService.save(date, request)

    @DeleteMapping("/{date}")
    @Operation(summary = "공휴일 삭제")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteHoliday(@PathVariable date: LocalDate) = holidayService.delete(date)
}
