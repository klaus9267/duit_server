package duit.server.domain.event.dto

import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.eventtype.service.EventTypeSnapshot
import duit.server.domain.host.dto.HostResponse
import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

data class EventResponseV2(
    val id: Long,
    val title: String,
    @field:Schema(description = "행사 시작 일시. 공모전·서포터즈처럼 행사 기간이 없는 행사는 null", nullable = true)
    val startAt: LocalDateTime?,
    val endAt: LocalDateTime?,
    val recruitmentStartAt: LocalDateTime?,
    val recruitmentEndAt: LocalDateTime?,
    val uri: String,
    val thumbnail: String?,
    @field:Schema(
        description = "[Deprecated: eventTypeCode·eventTypeName 사용] 유형 11개가 박혀 있는 옛 앱용 유형. 관리자가 추가한 유형은 대신 보일 기본 유형(legacyCode)이다",
        deprecated = true,
        allowableValues = ["CONFERENCE", "SEMINAR", "WEBINAR", "WORKSHOP", "CONTEST", "CONTINUING_EDUCATION", "EDUCATION", "VOLUNTEER", "TRAINING", "SUPPORTERS", "ETC"]
    )
    val eventType: String,
    @field:Schema(description = "행사 유형 코드 (GET /api/v1/event-types 의 code)", example = "CONFERENCE")
    val eventTypeCode: String,
    @field:Schema(description = "행사 유형 이름. 유형 목록을 아직 못 받았거나 목록에 없는 코드일 때 그대로 보여 준다", example = "컨퍼런스/학술대회")
    val eventTypeName: String,
    val eventStatus: EventStatus,
    val eventStatusGroup: EventStatusGroup,
    // TODO(P-15): 구 클라이언트 호환용 (= hosts 의 첫 번째). 모든 클라이언트가 hosts 로 전환되면 제거
    @field:Schema(description = "[Deprecated: hosts 사용] 첫 번째 주최", deprecated = true)
    val host: HostResponse,
    @field:Schema(description = "주최 목록 (등록 순서)")
    val hosts: List<HostResponse>,
    val viewCount: Int,
    val isBookmarked: Boolean = false
) {
    companion object {
        /** [types]: 응답에 쓸 유형 목록. 여러 행사를 만들 때는 EventTypeCatalog.snapshotContaining 으로 한 번 받아 나눠 쓴다 */
        fun from(event: Event, types: EventTypeSnapshot, isBookmarked: Boolean = false): EventResponseV2 {
            val hosts = event.hosts.map(HostResponse::from)
            return EventResponseV2(
                id = event.id!!,
                title = event.title,
                startAt = event.startAt,
                endAt = event.endAt,
                recruitmentStartAt = event.recruitmentStartAt,
                recruitmentEndAt = event.recruitmentEndAt,
                uri = event.uri,
                thumbnail = event.thumbnail,
                eventType = types.legacyCodeOf(event.eventType),
                eventTypeCode = event.eventType,
                eventTypeName = types.nameOf(event.eventType),
                eventStatus = event.status,
                eventStatusGroup = event.statusGroup,
                host = hosts.first(),
                hosts = hosts,
                viewCount = event.view.count,
                isBookmarked = isBookmarked
            )
        }
    }
}
