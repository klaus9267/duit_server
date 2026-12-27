package duit.server.domain.assistant.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.application.common.ErrorCode
import duit.server.application.common.RequireAuth
import duit.server.application.security.SecurityUtil
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.dto.AssistantActionResponse
import duit.server.domain.assistant.dto.AssistantCancelResponse
import duit.server.domain.assistant.dto.AssistantDutyAccessRequest
import duit.server.domain.assistant.dto.AssistantFeedbackRequest
import duit.server.domain.assistant.dto.AssistantHistoryResponse
import duit.server.domain.assistant.dto.AssistantMemoriesResponse
import duit.server.domain.assistant.dto.AssistantMemoryCreateRequest
import duit.server.domain.assistant.dto.AssistantMemoryResponse
import duit.server.domain.assistant.dto.AssistantMemorySettingsRequest
import duit.server.domain.assistant.dto.AssistantMemoryUpdateRequest
import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.dto.AssistantStatusResponse
import duit.server.domain.assistant.dto.AssistantWidgetInputsRequest
import duit.server.domain.assistant.dto.AssistantWidgetInputsResponse
import duit.server.domain.assistant.entity.AssistantMemorySource
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.AssistantRunner
import duit.server.domain.assistant.runtime.TurnChannel
import duit.server.domain.assistant.service.AssistantActionService
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.AssistantConversationEraser
import duit.server.domain.assistant.service.AssistantDutyAccess
import duit.server.domain.assistant.service.AssistantException
import duit.server.domain.assistant.service.AssistantMemoryService
import duit.server.domain.assistant.service.AssistantThreadService
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.service.AssistantWidgetInputService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.persistence.EntityNotFoundException
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.Valid
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

/**
 * AI 비서 API. 모든 경로가 로그인한 사용자 자신의 대화·기억·버튼만 다룬다 (사용자 ID 를 받는 인자가 없다).
 * 메시지와 다시 붙기는 SSE 로 답한다: 시작하지 못해도 HTTP 오류 대신 error 이벤트 하나로 알려 클라이언트가 한곳에서 처리하게 한다.
 */
@RestController
@RequestMapping("api/v1/assistant")
@Tag(name = "AI Assistant", description = "AI 비서 (대화·기억·버튼). 클라이언트 계약은 rules/assistant.md")
class AssistantController(
    private val turnService: AssistantTurnService,
    private val memoryService: AssistantMemoryService,
    private val threadService: AssistantThreadService,
    private val actionService: AssistantActionService,
    private val widgetInputService: AssistantWidgetInputService,
    private val dutyAccess: AssistantDutyAccess,
    private val conversationEraser: AssistantConversationEraser,
    private val liveHub: AssistantLiveHub,
    private val securityUtil: SecurityUtil,
    private val objectMapper: ObjectMapper,
    private val properties: AssistantProperties,
    private val clock: AssistantClock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @PostMapping("messages")
    @Operation(
        summary = "질문 보내기 (SSE)",
        description = """답을 text/event-stream 으로 흘린다. 이벤트: snapshot(지금까지의 조각) → status / text_delta / text_replace / widget / confirm / notice / suggestions … → done.
시작하지 못하면(한도·점검·바쁨·형식 오류) error 이벤트 {code, message, retryAfterSeconds} 하나를 보내고 닫는다.
같은 clientMessageId 로 다시 보내면 새로 묻지 않고 그 차례에 다시 붙는다. 연결이 끊겨도 답은 서버에서 끝까지 만들어 저장된다.
근무표를 읽어도 되는지 묻고 멈춘 차례는, 읽어도 된다고 한 뒤 같은 clientMessageId 로 다시 보내면 그 자리에서 답이 이어진다."""
    )
    @RequireAuth
    fun sendMessage(@RequestBody request: AssistantMessageRequest, response: HttpServletResponse): SseEmitter {
        val scope = AssistantUserScope.fromAuthenticatedRequest(securityUtil)
        return stream(response) { turnService.start(scope, request) }
    }

    @GetMapping("turns/{turnId}/stream")
    @Operation(summary = "답에 다시 붙기 (SSE)", description = "snapshot 으로 지금까지의 조각을 받고 이어서 이벤트를 받는다. 끝난 차례면 snapshot 과 done 을 받고 닫힌다")
    @RequireAuth
    fun reattach(@PathVariable turnId: Long, response: HttpServletResponse): SseEmitter {
        val userId = securityUtil.getCurrentUserId()
        return stream(response) { turnService.attach(userId, turnId) }
    }

    @PostMapping("turns/{turnId}/cancel")
    @Operation(summary = "답 멈추기", description = "만들던 답을 멈춘다. 그때까지 보인 내용은 저장된다")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun cancel(@PathVariable turnId: Long): AssistantCancelResponse = turnService.cancel(securityUtil.getCurrentUserId(), turnId)

    @PutMapping("turns/{turnId}/feedback")
    @Operation(summary = "답 평가", description = "좋아요(UP)·아쉬워요(DOWN). feedback 을 비우면 평가를 지운다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun feedback(@PathVariable turnId: Long, @Valid @RequestBody request: AssistantFeedbackRequest) =
        turnService.feedback(securityUtil.getCurrentUserId(), turnId, request)

    @PutMapping("turns/{turnId}/widgets/{widgetId}/inputs")
    @Operation(
        summary = "위젯 입력 저장",
        description = """답 위젯 하나에 사용자가 넣은 값(퀴즈에서 고른 답, 입력칸·선택지·체크리스트의 값)을 통째로 저장한다. 앱은 입력이 멈추면 조용히 보낸다.
저장하면 revision 이 1씩 오르고, 대화 화면을 연 이 사용자의 모든 기기가 실시간 알림 widget_inputs 를 받는다 (deviceId 로 보낸 기기를 알아본다).
비서는 다음 질문 앞의 [위젯 입력]으로 이 값을 본다. 같은 값을 다시 보내면 revision 은 그대로다. 내 차례·그 차례의 위젯이 아니면 404."""
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun saveWidgetInputs(
        @PathVariable turnId: Long,
        @PathVariable widgetId: String,
        @RequestBody request: AssistantWidgetInputsRequest,
    ): AssistantWidgetInputsResponse = widgetInputService.save(securityUtil.getCurrentUserId(), turnId, widgetId, request)

    @GetMapping("events")
    @Operation(
        summary = "실시간 알림 (SSE)",
        description = """대화 화면을 연 동안 붙어 있는다. 먼저 hello{latestTurnId, runningTurnId, heartbeatSeconds} 를 받고,
이 사용자가 어느 기기에서든 질문하면 turn{turnId, clientMessageId, userText, screen, ref, status, createdAt}, 위젯에 값을 넣으면 widget_inputs{turnId, widgetId, inputs, revision, updatedAt, deviceId} 를 받는다.
이미 아는 차례의 turn 이 다시 오면 멈춰 둔 답이 이어지는 것이니 그 차례에 다시 붙는다. history_changed{} 를 받으면 지난 대화를 지웠거나 고친 것이니 기록을 처음부터 다시 읽는다.
heartbeatSeconds 마다 ping 주석이 온다. 연결은 30분 뒤 닫히니 다시 붙고, 다시 붙으면 기록 API 로 놓친 것을 따라잡는다."""
    )
    @RequireAuth
    fun events(response: HttpServletResponse): SseEmitter {
        val userId = securityUtil.getCurrentUserId()
        response.setHeader("Cache-Control", "no-cache")
        // 앞단 프록시(nginx)가 이벤트를 모아 보내지 않게 한다
        response.setHeader("X-Accel-Buffering", "no")
        val emitter = SseEmitter(properties.run.liveTimeout.toMillis())
        val connection = SseLiveConnection(securityUtil.getCurrentDeviceOrNull(), emitter, objectMapper)
        val close = Runnable {
            connection.markClosed()
            liveHub.disconnect(userId, connection)
        }
        emitter.onTimeout(close)
        emitter.onError { close.run() }
        emitter.onCompletion(close)
        // 붙인 뒤에 hello 를 보낸다: 그 사이의 알림도 놓치지 않는다 (순서가 바뀌어도 앱은 기록으로 맞춘다)
        liveHub.connect(userId, connection)
        try {
            connection.send("hello", turnService.liveHello(userId))
        } catch (e: Exception) {
            log.warn("AI 비서 실시간 알림 hello 를 보내지 못했습니다: user={}", userId, e)
            connection.complete()
        }
        return emitter
    }

    @GetMapping("status")
    @Operation(summary = "비서 상태", description = "지금 쓸 수 있는지, 오늘 남은 질문 수, 답하는 중인 차례, 보던 화면에 맞춘 추천 질문")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun status(
        @Parameter(description = "보던 화면 (AssistantScreen)", example = "JOB_DETAIL") @RequestParam(required = false) screen: String?,
        @Parameter(description = "보던 항목", example = "job:123") @RequestParam(required = false) ref: String?,
    ): AssistantStatusResponse = turnService.status(securityUtil.getCurrentUserId(), AssistantScreenContext.of(screen, ref))

    @GetMapping("messages")
    @Operation(summary = "대화 기록", description = "최근 차례부터 size 개를 오래된 순으로 준다. 더 앞선 기록은 before=nextBefore")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun history(
        @Parameter(description = "이 차례보다 앞선 기록") @RequestParam(required = false) before: Long?,
        @Parameter(description = "개수 (1~50)") @RequestParam(defaultValue = "20") size: Int,
    ): AssistantHistoryResponse = turnService.history(securityUtil.getCurrentUserId(), before, size)

    @DeleteMapping("messages")
    @Operation(
        summary = "대화 지우기",
        description = "나눈 대화를 모두 지운다. 비서가 기억하는 것과 오늘 물은 횟수, 근무표 읽기 설정은 남는다. 답을 쓰는 중이면 409 ASSISTANT_BUSY",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun clearHistory() = conversationEraser.clear(securityUtil.getCurrentUserId())

    @PutMapping("duty-access")
    @Operation(
        summary = "근무표 읽기 켜기·끄기",
        description = "켜면 비서가 내 근무 종류와 시각을 읽고 답한다. 끄면 바로 읽지 못하고, 근무표를 보고 한 지난 답도 다시 보지 못한다. 지금 값은 GET /status 의 dutyAccess",
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun changeDutyAccess(@Valid @RequestBody request: AssistantDutyAccessRequest) {
        val userId = securityUtil.getCurrentUserId()
        threadService.ensure(userId)
        dutyAccess.change(userId, request.allowed!!)
    }

    @GetMapping("memories")
    @Operation(summary = "기억 목록", description = "비서가 이 사용자에 대해 기억하는 것")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun memories(): AssistantMemoriesResponse {
        val userId = securityUtil.getCurrentUserId()
        return AssistantMemoriesResponse(
            enabled = memoryService.isEnabled(userId),
            limit = AssistantMemoryService.MAX_MEMORIES,
            items = memoryService.list(userId).map(AssistantMemoryResponse::from),
        )
    }

    @PostMapping("memories")
    @Operation(summary = "기억 추가", description = "같은 내용이 있으면 그 기억을 돌려준다. 가득 찼거나 기억이 꺼져 있으면 409")
    @RequireAuth
    @ResponseStatus(HttpStatus.CREATED)
    fun addMemory(@Valid @RequestBody request: AssistantMemoryCreateRequest): AssistantMemoryResponse =
        AssistantMemoryResponse.from(
            memoryService.save(securityUtil.getCurrentUserId(), request.category!!, request.content!!, AssistantMemorySource.USER)
        )

    @PatchMapping("memories/{memoryId}")
    @Operation(summary = "기억 고치기")
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun updateMemory(@PathVariable memoryId: Long, @Valid @RequestBody request: AssistantMemoryUpdateRequest): AssistantMemoryResponse =
        AssistantMemoryResponse.from(memoryService.update(securityUtil.getCurrentUserId(), memoryId, request.category, request.content))

    @DeleteMapping("memories/{memoryId}")
    @Operation(summary = "기억 지우기")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteMemory(@PathVariable memoryId: Long) {
        if (memoryService.delete(securityUtil.getCurrentUserId(), listOf(memoryId)) == 0) throw EntityNotFoundException("기억을 찾을 수 없습니다")
    }

    @DeleteMapping("memories")
    @Operation(summary = "기억 모두 지우기")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteAllMemories() {
        memoryService.deleteAll(securityUtil.getCurrentUserId())
    }

    @PutMapping("memories/settings")
    @Operation(summary = "기억 기능 켜기·끄기", description = "끄면 비서가 기억을 프롬프트에 쓰지도 새로 저장하지도 않는다. 저장된 기억은 남는다")
    @RequireAuth
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun memorySettings(@Valid @RequestBody request: AssistantMemorySettingsRequest) {
        val userId = securityUtil.getCurrentUserId()
        threadService.ensure(userId)
        memoryService.setEnabled(userId, request.enabled!!, clock.now())
    }

    @PostMapping("actions/{actionId}")
    @Operation(
        summary = "위젯·확인 버튼 실행",
        description = "답에 있던 서버 버튼(북마크·알림 구독·해제·근무표 읽기)을 실행한다. 내 버튼만 실행된다 (남의 버튼은 404). 이미 누른 버튼은 alreadyHandled=true. " +
            "resendQuestion=true 면 버튼이 있던 차례의 질문을 같은 clientMessageId 로 다시 보내 답을 잇는다"
    )
    @RequireAuth
    @ResponseStatus(HttpStatus.OK)
    fun runAction(@PathVariable actionId: String): AssistantActionResponse {
        require(ACTION_ID.matches(actionId)) { "버튼 ID 형식이 올바르지 않습니다" }
        return AssistantActionResponse.from(actionService.execute(securityUtil.getCurrentUserId(), actionId, clock.now()))
    }

    private fun stream(response: HttpServletResponse, open: () -> TurnChannel): SseEmitter {
        response.setHeader("Cache-Control", "no-cache")
        // 앞단 프록시(nginx)가 이벤트를 모아 보내지 않게 한다
        response.setHeader("X-Accel-Buffering", "no")
        val emitter = SseEmitter(properties.run.streamTimeout.toMillis())
        val subscriber = SseTurnSubscriber(emitter, objectMapper)
        var channel: TurnChannel? = null
        emitter.onTimeout { subscriber.markClosed(); channel?.unsubscribe(subscriber) }
        emitter.onError { subscriber.markClosed(); channel?.unsubscribe(subscriber) }
        emitter.onCompletion { subscriber.markClosed(); channel?.unsubscribe(subscriber) }
        try {
            channel = open()
            channel.subscribe(subscriber)
        } catch (e: Exception) {
            subscriber.fail(errorOf(e))
        }
        return emitter
    }

    private fun errorOf(e: Exception): ObjectNode {
        val node = objectMapper.createObjectNode()
        when (e) {
            is AssistantException -> {
                node.put("code", e.errorCode.name).put("message", e.message)
                e.retryAfterSeconds?.let { node.put("retryAfterSeconds", it) }
            }
            is IllegalArgumentException -> node.put("code", ErrorCode.INVALID_REQUEST.name).put("message", e.message ?: ErrorCode.INVALID_REQUEST.message)
            is EntityNotFoundException -> node.put("code", ErrorCode.NOT_FOUND.name).put("message", e.message ?: ErrorCode.NOT_FOUND.message)
            else -> {
                log.error("AI 비서 스트림을 열지 못했습니다", e)
                node.put("code", "ASSISTANT_FAILED").put("message", AssistantRunner.FAILED_TEXT)
            }
        }
        return node
    }

    companion object {
        private val ACTION_ID = Regex("^[A-Za-z0-9_-]{8,40}$")
    }
}
