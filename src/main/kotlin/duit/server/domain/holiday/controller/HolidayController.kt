package duit.server.domain.holiday.controller

import duit.server.domain.holiday.dto.HolidayResponse
import duit.server.domain.holiday.service.HolidayService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/holidays")
@Tag(name = "Holiday", description = "공휴일")
class HolidayController(
    private val holidayService: HolidayService,
) {

    @GetMapping
    @Operation(
        summary = "공휴일 목록",
        description = "서버가 아는 공휴일을 날짜순으로 모두 준다 (2025년부터 정해진 해까지. 대체공휴일·임시공휴일·선거일 포함). " +
            "임시공휴일이 새로 정해질 수 있으니 앱은 하루에 한 번쯤 다시 받는다",
    )
    @ResponseStatus(HttpStatus.OK)
    fun getHolidays(): List<HolidayResponse> = holidayService.getHolidays()
}
