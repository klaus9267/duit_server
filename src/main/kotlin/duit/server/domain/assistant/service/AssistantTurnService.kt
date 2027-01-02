package duit.server.domain.assistant.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.application.common.ErrorCode
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.dto.AssistantCancelResponse
import duit.server.domain.assistant.dto.AssistantFeedbackRequest
import duit.server.domain.assistant.dto.AssistantHistoryResponse
import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.dto.AssistantQuotaResponse
import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.dto.AssistantStatusResponse
import duit.server.domain.assistant.dto.AssistantTurnResponse
import duit.server.domain.assistant.dto.AssistantWidgetInputsState
import duit.server.domain.assistant.entity.AssistantTurn
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.entity.TurnUsage
import duit.server.domain.assistant.guard.AssistantInputSanitizer
import duit.server.domain.assistant.repository.AssistantMemoryRepository
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.AssistantRunner
import duit.server.domain.assistant.runtime.TurnChannel
import duit.server.domain.assistant.runtime.TurnHub
import duit.server.domain.assistant.runtime.TurnJob
import duit.server.domain.duty.service.DutySpaceRoleReader
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.core.task.TaskRejectedException
import org.springframework.data.domain.Limit
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate

/**
 * 사용자 요청에서 차례를 시작하고, 다시 붙고, 멈추고, 기록을 돌려준다.
 *
 * 질문을 받는 순서: 형식 확인 → 같은 메시지 ID 면 그 차례에 다시 붙기 → 서비스가 열려 있는지 → 차례 잠금(한 사용자 한 차례)
 * → 하루 한도 예약 → 차례 저장 → 실행 풀에 넣기. 중간에 실패하면 앞 단계를 되돌린다 (잠금 풀기, 한도 돌려주기).
 * 근무표를 읽어도 되는지 묻고 멈춘 차례는, 읽어도 된다고 한 뒤 같은 메시지 ID 로 다시 보내면 같은 자리에서 처음부터 답한다.
 */
@Service
class AssistantTurnService(
    private val usageService: AssistantUsageService,
    private val threadService: AssistantThreadService,
    private val turnRepository: AssistantTurnRepository,
    private val memoryRepository: AssistantMemoryRepository,
    private val userRepository: UserRepository,
    private val runner: AssistantRunner,
    private val hub: TurnHub,
    private val liveHub: AssistantLiveHub,
    private val widgetInputService: AssistantWidgetInputService,
    private val dutyAccess: AssistantDutyAccess,
    private val dutySpaceRoleReader: DutySpaceRoleReader,
    private val objectMapper: ObjectMapper,
    private val transactionTemplate: TransactionTemplate,
    private val properties: AssistantProperties,
    private val clock: AssistantClock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** @throws AssistantException 받을 수 없다 (한도·점검·바쁨) */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun start(scope: AssistantUserScope, request: AssistantMessageRequest): TurnChannel {
        val userId = scope.userId
        val clientMessageId = request.clientMessageId?.trim().orEmpty()
        require(CLIENT_MESSAGE_ID.matches(clientMessageId)) { "clientMessageId 는 영문·숫자·-_:. 로 64자 이하여야 합니다" }
        val maxChars = properties.limits.maxInputChars
        val raw = request.text.orEmpty()
        // 다듬으면 짧아지는 글이 있어 넉넉히 받되, 다듬기 전에도 길이를 본다 (본문은 1MB 까지 올 수 있다)
        val text = if (raw.length <= maxChars * RAW_TEXT_MARGIN) AssistantInputSanitizer.sanitize(raw) else raw
        require(text.isNotEmpty()) { "메시지를 입력해 주세요" }
        require(text.length <= maxChars) { "메시지는 ${maxChars}자까지 보낼 수 있어요" }
        val screen = AssistantScreenContext.of(request.screen, request.ref)

        // 같은 질문을 다시 보냈다 (연결이 끊겨 다시 보냄): 새로 묻지 않고 그 차례에 붙는다. 멈춰 둔 질문만 이어서 답한다
        val asked = transactionTemplate.execute { turnRepository.findByClientMessageId(userId, clientMessageId) }
        if (asked != null && !(asked.isWaiting && dutyAccess.isAllowed(userId))) return attachTo(userId, asked)

        (usageService.availability(userId) as? AssistantUsageService.Availability.Closed)?.let { throw it.toException() }
        threadService.ensure(userId)
        val token = threadService.acquire(userId) ?: throw AssistantException(ErrorCode.ASSISTANT_BUSY)

        var reservedDate: LocalDate? = null
        var turn: AssistantTurn? = null
        var channel: TurnChannel? = null
        var submitted = false
        try {
            reservedDate = usageService.reserve(userId)
            val note = pendingNote(userId)
            val now = clock.now()
            turn = transactionTemplate.execute {
                // 서버가 죽어 RUNNING 으로 남은 차례를 정리한다 (잠금을 잡았으니 지금 도는 차례는 없다)
                turnRepository.interruptRunning(userId, now)
                if (asked == null) {
                    turnRepository.save(
                        AssistantTurn(
                            user = userRepository.getReferenceById(userId),
                            clientMessageId = clientMessageId,
                            userText = text,
                            contextJson = screen?.toJson(objectMapper),
                            widgetNote = note.text,
                        )
                    )
                } else {
                    turnRepository.findOwned(userId, asked.id!!)?.takeIf { it.isWaiting }?.apply { reopen(note.text) }
                }
            } ?: return attach(userId, asked!!.id!!) // 멈춰 둔 질문에 다른 기기가 먼저 대답했다

            val turnId = turn.id!!
            val createdAt = turn.createdAt ?: now
            val seen = AssistantScreenContext.fromJson(turn.contextJson, objectMapper)
            channel = TurnChannel(turnId, userId, clientMessageId, createdAt, token, objectMapper)
            hub.register(channel)
            // 어제 물은 것에 오늘 이어서 답할 수 있다. '내일' 은 답하는 때를 기준으로 안다
            val sentAt = if (asked == null) createdAt else now
            try {
                runner.submit(TurnJob(scope, turnId, turn.userText, seen, sentAt, reservedDate, channel, note.text, note.reported))
            } catch (e: TaskRejectedException) {
                throw AssistantException(ErrorCode.ASSISTANT_OVERLOADED)
            }
            submitted = true
            // 대화 화면을 연 다른 기기도 이 질문과 답을 바로 따라간다
            liveHub.publish(userId, "turn", turnEvent(turn, seen))
            return channel
        } finally {
            if (!submitted) {
                turn?.id?.let { abandon(userId, it, asked) }
                channel?.finish(AssistantTurnStatus.FAILED, "error", errorJson(ErrorCode.ASSISTANT_OVERLOADED.name, ErrorCode.ASSISTANT_OVERLOADED.message))
                if (asked != null) hub.forget(userId, asked.id)
                reservedDate?.let { usageService.refund(userId, it) }
                threadService.release(userId, token)
            }
        }
    }

    /** 돌리지 못한 차례를 끝낸다. 멈춰 둔 질문이었으면 멈춰 둔 채로 되돌려 다시 대답할 수 있게 한다 */
    private fun abandon(userId: Long, turnId: Long, asked: AssistantTurn?) = transactionTemplate.executeWithoutResult {
        val turn = turnRepository.findOwned(userId, turnId) ?: return@executeWithoutResult
        if (asked == null) {
            turn.finish(AssistantTurnStatus.FAILED, null, "[]", 0, TurnUsage.ZERO, "OVERLOADED", clock.now())
        } else {
            turn.finish(
                asked.status, asked.messagesJson, asked.partsJson ?: "[]", asked.tokenEstimate, TurnUsage.ZERO, asked.errorCode, asked.completedAt ?: clock.now(),
            )
        }
    }

    /** 지난 답의 위젯에 넣은 값 중 비서가 아직 모르는 것 (만들지 못해도 질문은 받는다) */
    private fun pendingNote(userId: Long): WidgetNote = try {
        widgetInputService.pendingNote(userId)
    } catch (e: Exception) {
        log.warn("AI 비서 위젯 입력을 붙이지 못했습니다: user={}", userId, e)
        WidgetNote.NONE
    }

    /** 차례에 다시 붙는다 (연결이 끊긴 뒤, 앱을 다시 열었을 때) */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun attach(userId: Long, turnId: Long): TurnChannel {
        hub.find(userId, turnId)?.let { return it }
        val turn = transactionTemplate.execute { turnRepository.findOwned(userId, turnId) }
            ?: throw EntityNotFoundException("대화를 찾을 수 없습니다")
        return attachTo(userId, turn)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun cancel(userId: Long, turnId: Long): AssistantCancelResponse {
        hub.find(userId, turnId)?.takeUnless { it.isFinished }?.let {
            it.cancelRequested.set(true)
            return AssistantCancelResponse(turnId, cancelled = true)
        }
        transactionTemplate.execute { turnRepository.findOwned(userId, turnId) } ?: throw EntityNotFoundException("대화를 찾을 수 없습니다")
        return AssistantCancelResponse(turnId, cancelled = false)
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun history(userId: Long, beforeTurnId: Long?, size: Int): AssistantHistoryResponse {
        require(size in 1..MAX_HISTORY_PAGE) { "size 는 1~${MAX_HISTORY_PAGE} 사이여야 합니다" }
        val page = transactionTemplate.execute { turnRepository.findHistory(userId, beforeTurnId, PageRequest.of(0, size + 1)) }.orEmpty()
        val hasMore = page.size > size
        val turns = page.take(size).reversed()
        val inputs = widgetInputService.forTurns(userId, turns.mapNotNull { it.id })
        val items = turns.map { toResponse(userId, it, inputs[it.id].orEmpty()) }
        return AssistantHistoryResponse(items, hasMore, if (hasMore) items.firstOrNull()?.turnId else null)
    }

    /** 실시간 알림에 붙자마자 보내는 hello: 가장 최근 차례와 답하는 중인 차례 (앱이 놓친 것을 기록 API 로 따라잡는다) */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun liveHello(userId: Long): ObjectNode {
        val latest = transactionTemplate.execute { turnRepository.findLatestSizes(userId, PageRequest.of(0, 1)).firstOrNull() }
        return objectMapper.createObjectNode().apply {
            put("latestTurnId", latest?.id)
            put("runningTurnId", runningTurnId(userId))
            put("heartbeatSeconds", properties.run.heartbeatInterval.seconds)
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun feedback(userId: Long, turnId: Long, request: AssistantFeedbackRequest) {
        transactionTemplate.executeWithoutResult {
            val turn = turnRepository.findOwned(userId, turnId) ?: throw EntityNotFoundException("대화를 찾을 수 없습니다")
            check(turn.status.isFinished) { "답이 끝난 뒤에 평가할 수 있어요" }
            turn.rate(request.feedback, request.reason)
        }
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun status(userId: Long, screen: AssistantScreenContext?): AssistantStatusResponse {
        val availability = usageService.availability(userId)
        val quota = usageService.quota(userId)
        val thread = threadService.find(userId)
        val hasMemories = thread?.memoryEnabled != false && (transactionTemplate.execute { memoryRepository.countOwned(userId) } ?: 0) > 0
        val closed = availability as? AssistantUsageService.Availability.Closed
        return AssistantStatusResponse(
            available = closed == null,
            code = closed?.code?.name,
            message = closed?.message,
            retryAfterSeconds = closed?.retryAfterSeconds,
            name = properties.persona.name,
            quota = AssistantQuotaResponse(quota.limit, quota.used, quota.remaining, quota.resetsAt),
            maxInputChars = properties.limits.maxInputChars,
            memoryEnabled = thread?.memoryEnabled ?: true,
            dutyAccess = thread?.dutyAccess ?: false,
            runningTurnId = runningTurnId(userId),
            suggestions = AssistantSuggestions.of(screen, hasMemories, dutySpaceRoleReader.read(listOf(userId))[userId]),
        )
    }

    private fun runningTurnId(userId: Long): Long? = transactionTemplate.execute { turnRepository.findRunningIds(userId, Limit.of(1)).firstOrNull() }

    /** 이 서버의 채널이 있으면 그 채널에, 없으면 저장된 차례로 만든 채널에 붙는다 */
    private fun attachTo(userId: Long, turn: AssistantTurn): TurnChannel {
        val turnId = turn.id!!
        hub.find(userId, turnId)?.let { return it }
        val channel = TurnChannel(turnId, userId, turn.clientMessageId, turn.createdAt ?: clock.now(), "", objectMapper)
        channel.restore(TurnParts.fromJson(turn.partsJson, objectMapper))
        if (turn.status.isFinished) {
            channel.finish(turn.status, "done", objectMapper.createObjectNode().put("turnId", turnId).put("status", turn.status.name))
        } else {
            // 다른 서버가 돌리고 있거나(배포 중) 서버가 죽어 끝나지 못한 차례
            channel.finish(
                turn.status,
                "error",
                errorJson("ASSISTANT_TURN_UNAVAILABLE", "답을 이어서 받을 수 없어요. 잠시 후 대화 기록에서 확인해 주세요."),
            )
        }
        return channel
    }

    private fun toResponse(userId: Long, turn: AssistantTurn, widgetInputs: Map<String, AssistantWidgetInputsState>): AssistantTurnResponse {
        val screen = AssistantScreenContext.fromJson(turn.contextJson, objectMapper)
        val live = turn.takeIf { it.status == AssistantTurnStatus.RUNNING }?.let { hub.find(userId, it.id!!) }
        val parts = live?.parts()?.let { TurnParts.toJson(it, objectMapper) }
            ?: turn.partsJson?.let { runCatching { objectMapper.readTree(it) }.getOrNull() }
            ?: objectMapper.createArrayNode()
        return AssistantTurnResponse(
            turnId = turn.id!!,
            clientMessageId = turn.clientMessageId,
            userText = turn.userText,
            screen = screen?.screen?.name,
            ref = screen?.ref?.key,
            status = turn.status,
            parts = parts,
            feedback = turn.feedback,
            createdAt = turn.createdAt,
            completedAt = turn.completedAt,
            widgetInputs = widgetInputs,
        )
    }

    /** 다른 기기에 알릴 새 질문 (기록의 한 항목과 같은 이름으로) */
    private fun turnEvent(turn: AssistantTurn, screen: AssistantScreenContext?): ObjectNode = objectMapper.createObjectNode().apply {
        put("turnId", turn.id!!)
        put("clientMessageId", turn.clientMessageId)
        put("userText", turn.userText)
        screen?.screen?.name?.let { put("screen", it) }
        screen?.ref?.key?.let { put("ref", it) }
        put("status", AssistantTurnStatus.RUNNING.name)
        put("createdAt", (turn.createdAt ?: clock.now()).toString())
    }

    private fun errorJson(code: String, message: String) = objectMapper.createObjectNode().put("code", code).put("message", message)

    companion object {
        private val CLIENT_MESSAGE_ID = Regex("^[A-Za-z0-9_:.\\-]{1,64}$")
        private const val RAW_TEXT_MARGIN = 4
        private const val MAX_HISTORY_PAGE = 50
    }
}
