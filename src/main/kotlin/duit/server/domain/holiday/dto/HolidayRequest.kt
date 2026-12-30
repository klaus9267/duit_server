package duit.server.domain.holiday.dto

import duit.server.domain.holiday.entity.Holiday
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class HolidayRequest(
    @field:NotBlank(message = "공휴일 이름은 필수입니다")
    @field:Size(max = Holiday.NAME_LENGTH, message = "공휴일 이름은 50자까지입니다")
    @field:Schema(description = "달력에 보일 이름", example = "임시공휴일")
    val name: String,
)
