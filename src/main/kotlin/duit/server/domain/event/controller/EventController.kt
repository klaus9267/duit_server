package duit.server.domain.event.controller

import duit.server.application.common.RequireAdmin
import duit.server.application.security.ClientIpResolver
import duit.server.domain.event.dto.*
import duit.server.domain.event.service.EventService
import duit.server.domain.event.service.EventSubmissionLimiter
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.*
import org.springframework.web.multipart.MultipartFile

@RestController
@RequestMapping("api/v1/events")
@Tag(name = "Event", description = "행사 관련 API")
class EventController(
    private val eventService: EventService,
    private val eventSubmissionLimiter: EventSubmissionLimiter,
    private val clientIpResolver: ClientIpResolver,
) {
    @PostMapping(consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(summary = "행사 생성", description = "행사를 생성합니다 (관리자 승인 필요). 주최는 data.hosts 로 여러 개 지정 가능(순서 유지, 응답 host = 첫 번째). 신규 주최 로고는 hostThumbnails 파트 + hosts[].thumbnailIndex 로 매핑. 로그인 없이 받으므로 짧은 시간에 너무 많이 보내면 429")
    @ResponseStatus(HttpStatus.CREATED)
    fun createEventByUser(
        @Valid @RequestPart("data") eventRequest: EventCreateRequest,
        @RequestPart("eventThumbnail", required = false)
        @Parameter(description = "행사 썸네일 이미지")
        eventThumbnail: MultipartFile?,
        @RequestPart("hostThumbnail", required = false)
        @Parameter(description = "[Deprecated: hostThumbnails 사용] 주최 기관 로고 이미지 (hostName 사용 시)", deprecated = true)
        hostThumbnail: MultipartFile?,
        @RequestPart("hostThumbnails", required = false)
        @Parameter(description = "주최 기관 로고 이미지 목록. data.hosts[].thumbnailIndex 로 매핑")
        hostThumbnails: List<MultipartFile>?,
        httpRequest: HttpServletRequest,
    ): EventResponseV2 {
        eventSubmissionLimiter.count(clientIpResolver.resolve(httpRequest))
        return eventService.createEvent(eventRequest, eventThumbnail, hostThumbnail, autoApprove = false, hostThumbnails.orEmpty())
    }

    @PostMapping("/admin", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(summary = "관리자 행사 생성", description = "관리자가 행사를 생성합니다 (자동 승인). 주최는 data.hosts 로 여러 개 지정 가능(순서 유지, 응답 host = 첫 번째). 신규 주최 로고는 hostThumbnails 파트 + hosts[].thumbnailIndex 로 매핑")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.CREATED)
    fun createEventByAdmin(
        @Valid @RequestPart("data") eventRequest: EventCreateRequest,
        @RequestPart("eventThumbnail", required = false)
        @Parameter(description = "행사 썸네일 이미지")
        eventThumbnail: MultipartFile?,
        @RequestPart("hostThumbnail", required = false)
        @Parameter(description = "[Deprecated: hostThumbnails 사용] 주최 기관 로고 이미지 (hostName 사용 시)", deprecated = true)
        hostThumbnail: MultipartFile?,
        @RequestPart("hostThumbnails", required = false)
        @Parameter(description = "주최 기관 로고 이미지 목록. data.hosts[].thumbnailIndex 로 매핑")
        hostThumbnails: List<MultipartFile>?
    ) = eventService.createEvent(eventRequest, eventThumbnail, hostThumbnail, autoApprove = true, hostThumbnails.orEmpty())

    @GetMapping
    @Operation(summary = "행사 목록 조회", description = "행사 목록을 페이지네이션으로 조회합니다")
    @ResponseStatus(HttpStatus.OK)
    fun getEvents(
        @Parameter(description = "종료된 행사 포함 여부", example = "false")
        includeFinished: Boolean? = true,
        @Parameter(description = "북마크된 행사 출력 여부", example = "false")
        isBookmarked: Boolean? = false,
        @Valid @ParameterObject
        param: EventPaginationParam
    ) = eventService.getEvents(param, isBookmarked, includeFinished)

    @GetMapping("calendar")
    @Operation(
        summary = "행사 달력 조회",
        description = """
            월별 달력에 그릴 행사를 조회합니다.

            - 행사 기간이나 모집 기간이 그 달에 걸치는 행사를 모두 포함합니다. 여러 달에 걸친 행사는 걸친 달마다 나옵니다
              - 행사 기간: 시작~종료. 종료가 없으면 시작일 하루
              - 모집 기간: 모집 시작~모집 마감. 한쪽만 있으면 그 날 하루, 둘 다 없으면 모집 기간으로는 포함하지 않습니다
              - 행사 기간이 없는 행사(공모전·서포터즈 등)는 모집 기간으로만 나옵니다
            - bookmarked=true (기본값): 로그인 필요 (없으면 401). 북마크한 행사만 나오고 isBookmarked 는 모두 true
            - bookmarked=false: 승인된 행사 전체. 로그인하지 않아도 되고, 로그인하면 isBookmarked 가 채워집니다
            - 승인 대기 행사는 나오지 않습니다. 행사 시작 시각 순으로 정렬하고, 행사 기간이 없으면 모집 시작(없으면 모집 마감) 시각을 씁니다
        """
    )
    @ResponseStatus(HttpStatus.OK)
    fun getEvents4Calendar(
        @Valid @ParameterObject
        param: Event4CalendarRequest
    ): List<EventResponseV2> = eventService.getEvents4Calendar(param)

    @PatchMapping("{eventId}/approve")
    @Operation(summary = "행사 승인", description = "행사를 승인합니다")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun approveEvent(@PathVariable eventId: Long) = eventService.updateStatus(eventId)

    @PutMapping("{eventId}", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    @Operation(summary = "행사 수정 (관리자)", description = "관리자가 행사를 수정합니다. data.hosts 를 보내면 주최 목록을 통째로 교체합니다. 신규 주최 로고는 hostThumbnails 파트 + hosts[].thumbnailIndex 로 매핑. 빠진 주최에 남은 행사와 구독자가 없으면 그 주최도 삭제합니다")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun updateEvent(
        @PathVariable eventId: Long,
        @Valid @RequestPart("data") updateRequest: EventUpdateRequest,
        @RequestPart("eventThumbnail", required = false)
        @Parameter(description = "행사 썸네일 이미지")
        eventThumbnail: MultipartFile?,
        @RequestPart("hostThumbnail", required = false)
        @Parameter(description = "[Deprecated: hostThumbnails 사용] 주최 기관 로고 이미지 (hostName 사용 시)", deprecated = true)
        hostThumbnail: MultipartFile?,
        @RequestPart("hostThumbnails", required = false)
        @Parameter(description = "주최 기관 로고 이미지 목록. data.hosts[].thumbnailIndex 로 매핑")
        hostThumbnails: List<MultipartFile>?
    ): EventResponse = eventService.updateEvent(eventId, updateRequest, eventThumbnail, hostThumbnail, hostThumbnails.orEmpty())

    @DeleteMapping("batch")
    @Operation(summary = "행사 목록 삭제(관리자)", description = "행사를 일괄 삭제합니다. 삭제한 행사의 주최에 남은 행사와 구독자가 없으면 그 주최도 삭제합니다")
    @RequireAdmin(allowApiKey = true)
    @ResponseStatus(HttpStatus.OK)
    fun deleteEvents(
        @RequestParam eventIds: List<Long>
    ) = eventService.deleteEvents(eventIds)
}