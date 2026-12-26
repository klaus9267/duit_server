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
import duit.server.domain.assistant.dto.AssistantScreen
import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.dto.AssistantStatusResponse
import duit.server.domain.assistant.dto.AssistantSuggestion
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
import duit.server.domain.assistant.ui.EntityKind
import duit.server.domain.user.repository.UserRepository
import jakarta.persistence.EntityNotFoundException
import org.slf4j.LoggerFactory
import org.springframework.core.task.TaskRejectedException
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
        val text = AssistantInputSanitizer.sanitize(request.text.orEmpty())
        require(text.isNotEmpty()) { "메시지를 입력해 주세요" }
        require(text.length <= properties.limits.maxInputChars) { "메시지는 ${properties.limits.maxInputChars}자까지 보낼 수 있어요" }
        val screen = AssistantScreenContext.of(request.screen, request.ref)

        // 같은 질문을 다시 보냈다 (연결이 끊겨 다시 보냄): 새로 묻지 않고 그 차례에 붙는다
        transactionTemplate.execute { turnRepository.findByClientMessageId(userId, clientMessageId) }?.let { return attachTo(userId, it) }

        (usageService.availability(userId) as? AssistantUsageService.Availability.Closed)?.let { throw it.toException() }
        threadService.ensure(userId)
        val token = threadService.acquire(userId) ?: throw AssistantException(ErrorCode.ASSISTANT_BUSY)

        var reservedDate: LocalDate? = null
        var turn: AssistantTurn? = null
        var channel: TurnChannel? = null
        var submitted = false
        try {
            reservedDate = usageService.reserve(userId)
            // 지난 답의 위젯에 넣은 값 중 비서가 아직 모르는 것 (만들지 못해도 질문은 받는다)
            val note = try {
                widgetInputService.pendingNote(userId)
            } catch (e: Exception) {
                log.warn("AI 비서 위젯 입력을 붙이지 못했습니다: user={}", userId, e)
                WidgetNote.NONE
            }
            val now = clock.now()
            turn = transactionTemplate.execute {
                // 서버가 죽어 RUNNING 으로 남은 차례를 정리한다 (잠금을 잡았으니 지금 도는 차례는 없다)
                turnRepository.interruptRunning(userId, now)
                turnRepository.save(
                    AssistantTurn(
                        user = userRepository.getReferenceById(userId),
                        clientMessageId = clientMessageId,
                        userText = text,
                        contextJson = screen?.toJson(objectMapper),
                        widgetNote = note.text,
                    )
                )
            }!!
            val turnId = turn.id!!
            val sentAt = turn.createdAt ?: now
            channel = TurnChannel(turnId, userId, clientMessageId, sentAt, token, objectMapper)
            hub.register(channel)
            try {
                runner.submit(TurnJob(scope, turnId, text, screen, sentAt, reservedDate, channel, note.text, note.reported))
            } catch (e: TaskRejectedException) {
                throw AssistantException(ErrorCode.ASSISTANT_OVERLOADED)
            }
            submitted = true
            // 대화 화면을 연 다른 기기도 이 질문과 답을 바로 따라간다
            liveHub.publish(userId, "turn", turnEvent(turn, screen))
            return channel
        } finally {
            if (!submitted) {
                turn?.id?.let { turnId ->
                    transactionTemplate.executeWithoutResult {
                        turnRepository.findOwned(userId, turnId)?.finish(
                            AssistantTurnStatus.FAILED, null, "[]", 0, TurnUsage.ZERO, "OVERLOADED", clock.now(),
                        )
                    }
                }
                channel?.finish(AssistantTurnStatus.FAILED, "error", errorJson(ErrorCode.ASSISTANT_OVERLOADED.name, ErrorCode.ASSISTANT_OVERLOADED.message))
                reservedDate?.let { usageService.refund(userId, it) }
                threadService.release(userId, token)
            }
        }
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
            latest?.let { put("latestTurnId", it.id) } ?: putNull("latestTurnId")
            latest?.takeIf { it.status == AssistantTurnStatus.RUNNING }?.let { put("runningTurnId", it.id) } ?: putNull("runningTurnId")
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
        val latest = transactionTemplate.execute { turnRepository.findHistory(userId, null, PageRequest.of(0, 1)).firstOrNull() }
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
            runningTurnId = latest?.takeIf { it.status == AssistantTurnStatus.RUNNING }?.id,
            suggestions = suggestions(screen, hasMemories),
        )
    }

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

    private fun suggestions(screen: AssistantScreenContext?, hasMemories: Boolean): List<AssistantSuggestion> {
        val ref = screen?.ref
        val contextual = when {
            ref?.kind == EntityKind.JOB -> listOf(
                AssistantSuggestion("핵심만 정리", "이 공고 핵심 조건만 정리해줘"),
                AssistantSuggestion("비슷한 공고", "이 공고랑 비슷한 조건의 다른 공고도 찾아줘"),
                AssistantSuggestion("병원 정보", "이 병원 정보랑 지금 모집 중인 공고 보여줘"),
                AssistantSuggestion("지원 준비", "이 공고 지원할 때 자기소개서랑 면접 준비 도와줘"),
            )
            ref?.kind == EntityKind.EVENT -> listOf(
                AssistantSuggestion("행사 요약", "이 행사 핵심만 정리해줘"),
                AssistantSuggestion("비슷한 행사", "이 행사랑 비슷한 다른 행사도 찾아줘"),
                AssistantSuggestion("북마크", "이 행사 북마크해줘"),
            )
            ref?.kind == EntityKind.COMPANY -> listOf(
                AssistantSuggestion("병원 한눈에", "이 병원 정보 한눈에 보여줘"),
                AssistantSuggestion("새 공고 알림", "이 병원 새 채용 공고 올라오면 알려줘"),
            )
            ref?.kind == EntityKind.VOLUNTEER -> listOf(
                AssistantSuggestion("신청 방법", "이 봉사 신청 방법이랑 자격 알려줘"),
                AssistantSuggestion("비슷한 봉사", "이 봉사랑 비슷한 다른 봉사도 찾아줘"),
            )
            screen?.screen == AssistantScreen.BOOKMARKS || screen?.screen == AssistantScreen.CALENDAR -> listOf(
                AssistantSuggestion("마감 임박 정리", "북마크한 공고랑 행사 마감 임박한 순으로 정리해줘"),
                AssistantSuggestion("지난 항목 정리", "북마크 중에 이미 끝난 행사 정리해줘"),
            )
            else -> emptyList()
        }
        val personal = if (hasMemories) listOf(AssistantSuggestion("내 조건 공고", "내 조건에 맞는 새 공고 있는지 찾아줘")) else emptyList()
        val general = listOf(
            AssistantSuggestion("신규 간호사 공고", "서울 신규 간호사 채용 공고 마감 순으로 보여줘"),
            AssistantSuggestion("이번 달 행사", "이번 달 간호 학술대회랑 세미나 알려줘"),
            AssistantSuggestion("수액 계산기", "수액 주입 속도 계산기 만들어줘"),
            AssistantSuggestion("국시 퀴즈", "간호 국가고시 대비 O/X 퀴즈 10문제 내줘"),
        )
        return (contextual + personal + general).distinctBy { it.text }.take(MAX_SUGGESTIONS)
    }

    private fun errorJson(code: String, message: String) = objectMapper.createObjectNode().put("code", code).put("message", message)

    companion object {
        private val CLIENT_MESSAGE_ID = Regex("^[A-Za-z0-9_:.\\-]{1,64}$")
        private const val MAX_HISTORY_PAGE = 50
        private const val MAX_SUGGESTIONS = 6
    }
}
