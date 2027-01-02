package duit.server.domain.event.dto

import duit.server.domain.event.entity.Event
import duit.server.domain.host.entity.Host
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import java.time.LocalDateTime

@ValidDateRange
data class EventCreateRequest(
    @field:NotBlank(message = "행사 제목은 필수입니다")
    @field:Size(max = MAX_EVENT_TITLE_LENGTH, message = "행사 제목은 {max}자까지 입력할 수 있습니다")
    @field:Schema(description = "행사 제목", example = "2025 AI 컨퍼런스")
    val title: String,

    @field:Schema(
        description = "행사 시작 일시 (선택). 공모전·서포터즈처럼 행사 기간이 따로 없으면 비운다. 비우면 모집 종료 일시가 필수이고 행사 종료 일시는 넣을 수 없다",
        example = "2025-02-15T09:00:00"
    )
    override val startAt: LocalDateTime?,

    @field:Schema(description = "행사 종료 일시 (선택, 행사 시작 일시가 있을 때만)", example = "2025-02-15T18:00:00")
    override val endAt: LocalDateTime?,

    @field:Schema(description = "모집 시작 일시", example = "2025-01-10T00:00:00")
    override val recruitmentStartAt: LocalDateTime?,

    @field:Schema(description = "모집 종료 일시. 행사 시작 일시가 없으면 필수 (모집 마감이 곧 행사 종료)", example = "2025-02-10T23:59:59")
    override val recruitmentEndAt: LocalDateTime?,

    @field:NotBlank(message = "행사 URL은 필수입니다")
    @field:Size(max = MAX_EVENT_URI_LENGTH, message = "행사 URL은 {max}자까지 입력할 수 있습니다")
    @field:Pattern(regexp = EVENT_URI_PATTERN, message = "행사 URL은 http:// 나 https:// 로 시작해야 합니다")
    @field:Schema(description = "행사 상세 정보 URL", example = "https://example.com/event/123")
    val uri: String,

    @field:Schema(
        description = "행사 유형 코드 (GET /api/v1/event-types 의 code). eventType 보다 먼저 쓴다. 둘 중 하나는 필수",
        example = "CONFERENCE"
    )
    val eventTypeCode: String? = null,

    @field:Schema(
        description = "[Deprecated: eventTypeCode 사용] 유형 11개가 앱에 박혀 있던 옛 클라이언트의 행사 유형. eventTypeCode 가 없을 때만 읽는다",
        example = "CONFERENCE",
        deprecated = true
    )
    val eventType: String? = null,

    @field:Valid
    @field:Size(min = 1, max = MAX_EVENT_HOSTS, message = "주최는 1개 이상 {max}개 이하로 입력해야 합니다")
    @field:Schema(description = "주최 목록 (순서 유지, 첫 번째 주최가 응답의 host 로 사용됨). hostId/hostName 과 함께 사용 불가")
    override val hosts: List<EventHostRequest>? = null,

    // TODO(P-15): 모든 클라이언트가 hosts 로 전환되면 hostId/hostName 제거
    @field:Schema(description = "[Deprecated: hosts 사용] 주최 기관 ID (기존 기관 사용 시)", example = "1", deprecated = true)
    override val hostId: Long? = null,

    @field:Schema(description = "[Deprecated: hosts 사용] 주최 기관명 (신규 기관 생성 시). hostId 와 함께 보내면 hostId 의 기관이 없을 때 이 이름으로 찾거나 만든다", example = "단국대학교 IT 대학", deprecated = true)
    @field:Size(max = MAX_HOST_NAME_LENGTH, message = "주최 기관명은 {max}자까지 입력할 수 있습니다")
    override val hostName: String? = null
) : EventHostSource, EventScheduleSource {
    /** [eventType] 은 [eventTypeCode]·[EventCreateRequest.eventType] 을 EventTypeResolver 로 확인한 코드 */
    fun toEntity(hosts: List<Host>, eventType: String): Event = Event(
        title = title,
        startAt = startAt,
        endAt = endAt,
        recruitmentStartAt = recruitmentStartAt,
        recruitmentEndAt = recruitmentEndAt,
        uri = uri,
        thumbnail = null,
        eventType = eventType,
        hosts = hosts
    )
}
