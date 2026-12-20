package duit.server.domain.eventtype.controller

import duit.server.domain.eventtype.dto.EventTypeResponse
import duit.server.domain.eventtype.service.EventTypeCatalog
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.CacheControl
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

@RestController
@RequestMapping("api/v1/event-types")
@Tag(name = "Event Type", description = "행사 유형")
class EventTypeController(
    private val catalog: EventTypeCatalog,
) {

    @GetMapping
    @Operation(
        summary = "행사 유형 목록",
        description = """보여 줄 순서대로 모든 행사 유형을 준다. 로그인하지 않아도 된다.

- 행사 응답의 eventTypeCode 를 code 로 찾아 name 을 보여 준다. 목록에 없는 코드는 eventTypeName 을 쓴다
- 목록 필터(typeCodes)·구독(eventTypeCode)·제보(eventTypeCode)에도 이 코드를 쓴다
- 관리자가 유형을 추가·수정·삭제하면 바뀐다. 응답을 저장해 두고 ETag 로 다시 확인한다 (If-None-Match → 바뀌지 않았으면 304)"""
    )
    fun getEventTypes(): ResponseEntity<List<EventTypeResponse>> {
        val snapshot = catalog.snapshot()
        return ResponseEntity.ok()
            .eTag(snapshot.etag)
            .cacheControl(CACHE_CONTROL)
            .body(snapshot.types.map(EventTypeResponse::from))
    }

    companion object {
        /** 5분은 그대로 쓰고, 그 뒤 하루는 저장해 둔 목록을 보여 주며 뒤에서 다시 확인한다 */
        private val CACHE_CONTROL: CacheControl = CacheControl.maxAge(Duration.ofMinutes(5))
            .cachePublic()
            .staleWhileRevalidate(Duration.ofDays(1))
    }
}
