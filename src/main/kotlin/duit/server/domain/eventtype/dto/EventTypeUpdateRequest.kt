package duit.server.domain.eventtype.dto

import duit.server.domain.eventtype.entity.EventType
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

@Schema(description = "행사 유형 수정. 보낸 값만 바꾼다")
data class EventTypeUpdateRequest(
    @field:Size(min = 1, max = EventType.NAME_LENGTH, message = "유형 이름은 1~30자입니다")
    @field:Schema(description = "보여 줄 이름", example = "인턴십·수련")
    val name: String? = null,

    @field:Size(min = 1, max = EventType.DESCRIPTION_LENGTH, message = "유형 설명은 1~300자입니다")
    @field:Schema(description = "어떤 행사가 이 유형인지")
    val description: String? = null,

    @field:Pattern(regexp = EventType.CODE_PATTERN, message = "옛 앱에서 보일 유형은 기본 유형 코드여야 합니다")
    @field:Schema(description = "옛 앱에서 이 유형 대신 보일 기본 유형. 기본 유형은 바꿀 수 없다", example = "TRAINING")
    val legacyCode: String? = null,
)
