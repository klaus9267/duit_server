package duit.server.domain.eventtype.controller

import duit.server.application.common.RequireAdmin
import duit.server.domain.eventtype.dto.EventTypeAdminResponse
import duit.server.domain.eventtype.dto.EventTypeCreateRequest
import duit.server.domain.eventtype.dto.EventTypeOrderRequest
import duit.server.domain.eventtype.dto.EventTypeUpdateRequest
import duit.server.domain.eventtype.service.EventTypeService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("api/v1/admin/event-types")
@Tag(name = "Admin Event Type", description = "행사 유형 관리 (관리자·운영 도구 API 키)")
class AdminEventTypeController(
    private val eventTypeService: EventTypeService,
) {

    @GetMapping
    @Operation(summary = "행사 유형 목록 (관리용)", description = "유형별 행사·구독 수와 지울 수 있는지를 함께 준다")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun getEventTypes(): List<EventTypeAdminResponse> = eventTypeService.getEventTypes()

    @PostMapping
    @Operation(
        summary = "행사 유형 추가",
        description = """기타 바로 앞에 추가한다. 코드는 만든 뒤 바꿀 수 없다.

legacyCode 는 유형 목록이 앱에 박혀 있는 옛 앱에서 이 유형 대신 보일 기본 유형이다. 옛 앱의 그 유형 필터에도 이 유형 행사가 나온다.
코드나 이름이 이미 있으면 409"""
    )
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.CREATED)
    fun createEventType(@Valid @RequestBody request: EventTypeCreateRequest): EventTypeAdminResponse =
        eventTypeService.create(request)

    @PatchMapping("{code}")
    @Operation(summary = "행사 유형 수정", description = "보낸 값(이름·설명·legacyCode)만 바꾼다. 기본 유형의 legacyCode 는 바꿀 수 없다")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun updateEventType(
        @PathVariable code: String,
        @Valid @RequestBody request: EventTypeUpdateRequest,
    ): EventTypeAdminResponse = eventTypeService.update(code, request)

    @PutMapping("order")
    @Operation(summary = "행사 유형 순서 변경", description = "모든 유형 코드를 보여 줄 순서대로 보낸다. 그사이 목록이 바뀌었으면 409")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun reorderEventTypes(@Valid @RequestBody request: EventTypeOrderRequest): List<EventTypeAdminResponse> =
        eventTypeService.reorder(request)

    @DeleteMapping("{code}")
    @Operation(
        summary = "행사 유형 삭제",
        description = "이 유형의 행사가 하나라도 있으면 409 (승인 대기 포함). 기타는 지울 수 없다. 이 유형의 구독은 함께 지워진다"
    )
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteEventType(@PathVariable code: String) = eventTypeService.delete(code)
}
