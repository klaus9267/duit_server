package duit.server.domain.eventtype.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotEmpty

@Schema(description = "행사 유형 순서")
data class EventTypeOrderRequest(
    @field:NotEmpty(message = "유형 코드 목록은 필수입니다")
    @field:Schema(
        description = "모든 유형 코드를 보여 줄 순서대로. 지금 목록과 코드가 하나라도 다르면 409",
        example = "[\"CONFERENCE\", \"SEMINAR\", \"WEBINAR\", \"WORKSHOP\", \"CONTEST\", \"CONTINUING_EDUCATION\", \"EDUCATION\", \"VOLUNTEER\", \"TRAINING\", \"INTERNSHIP\", \"SUPPORTERS\", \"ETC\"]",
    )
    val codes: List<String>,
)
