package duit.server.domain.eventtype.dto

import duit.server.domain.eventtype.entity.EventType
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

@Schema(description = "행사 유형 (관리용)")
data class EventTypeAdminResponse(
    @field:Schema(description = "유형 코드", example = "INTERNSHIP")
    val code: String,

    @field:Schema(description = "보여 줄 이름", example = "인턴십·수련")
    val name: String,

    @field:Schema(description = "어떤 행사가 이 유형인지")
    val description: String,

    @field:Schema(description = "보여 줄 순서 (작을수록 앞)", example = "100")
    val displayOrder: Int,

    @field:Schema(
        description = "유형 목록이 앱에 박혀 있는 옛 앱에서 이 유형 대신 보일 기본 유형. 기본 유형은 자기 자신",
        example = "TRAINING",
    )
    val legacyCode: String,

    @field:Schema(description = "옛 앱도 아는 기본 유형(11개)인지. 기본 유형은 legacyCode 를 바꿀 수 없다")
    val builtIn: Boolean,

    @field:Schema(description = "이 유형의 행사 수 (승인 대기 포함)", example = "8")
    val eventCount: Long,

    @field:Schema(description = "이 유형을 구독한 사용자 수", example = "3")
    val subscriptionCount: Long,

    @field:Schema(description = "지울 수 있는지. 행사가 없고, 기타가 아니고, 다른 유형의 대체 유형(legacyCode)이 아니어야 한다 (지우면 구독도 함께 지워진다)")
    val deletable: Boolean,

    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
) {
    companion object {
        fun from(type: EventType, eventCount: Long, subscriptionCount: Long, usedAsLegacyCode: Boolean) = EventTypeAdminResponse(
            code = type.code,
            name = type.name,
            description = type.description,
            displayOrder = type.displayOrder,
            legacyCode = type.legacyCode,
            builtIn = type.isBuiltIn,
            eventCount = eventCount,
            subscriptionCount = subscriptionCount,
            deletable = type.code != EventType.ETC && eventCount == 0L && !usedAsLegacyCode,
            createdAt = type.createdAt,
            updatedAt = type.updatedAt,
        )
    }
}
