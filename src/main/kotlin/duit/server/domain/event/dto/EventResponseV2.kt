package duit.server.domain.event.dto

import duit.server.domain.event.entity.Event
import duit.server.domain.event.entity.EventStatus
import duit.server.domain.event.entity.EventStatusGroup
import duit.server.domain.event.entity.EventType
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
    val eventType: EventType,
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
        fun from(event: Event, isBookmarked: Boolean = false): EventResponseV2 {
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
                eventType = event.eventType,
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
