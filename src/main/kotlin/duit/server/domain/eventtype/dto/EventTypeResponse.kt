package duit.server.domain.eventtype.dto

import duit.server.domain.eventtype.service.EventTypeInfo
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "행사 유형")
data class EventTypeResponse(
    @field:Schema(description = "유형 코드. 행사의 eventTypeCode, 목록 필터 typeCodes, 구독의 eventTypeCode 에 쓴다", example = "CONFERENCE")
    val code: String,

    @field:Schema(description = "보여 줄 이름", example = "컨퍼런스/학술대회")
    val name: String,

    @field:Schema(description = "어떤 행사가 이 유형인지", example = "학회·협회가 여는 학술대회, 심포지엄, 컨퍼런스, 포럼")
    val description: String,

    @field:Schema(description = "보여 줄 순서 (작을수록 앞)", example = "10")
    val displayOrder: Int,
) {
    companion object {
        fun from(type: EventTypeInfo) = EventTypeResponse(
            code = type.code,
            name = type.name,
            description = type.description,
            displayOrder = type.displayOrder,
        )
    }
}
