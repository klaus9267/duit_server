package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.config.AssistantConfig
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.dto.AssistantSuggestion
import duit.server.domain.assistant.entity.AssistantTurn
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.entity.TurnUsage
import duit.server.domain.assistant.guard.AssistantOutputGuard
import duit.server.domain.assistant.guard.AssistantTextSanitizer
import duit.server.domain.assistant.guard.SaidText
import duit.server.domain.assistant.prompt.AssistantPrompts
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.repository.AssistantWidgetInputRepository
import duit.server.domain.assistant.service.AssistantActionService
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.AssistantThreadService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.service.TokenEstimator
import duit.server.domain.assistant.service.TurnParts
import duit.server.domain.assistant.tool.AssistantToolRegistry
import duit.server.domain.assistant.tool.ConfirmAction
import duit.server.domain.assistant.tool.GetMyDutiesTool
import duit.server.domain.assistant.tool.RunScriptTool
import duit.server.domain.assistant.tool.ToolContext
import duit.server.domain.assistant.tool.ToolFailure
import duit.server.domain.assistant.tool.ToolTurnOutput
import duit.server.domain.assistant.ui.ServerActionSpec
import duit.server.infrastructure.external.discord.DiscordService
import duit.server.infrastructure.external.llm.ChatCompletion
import duit.server.infrastructure.external.llm.ChatMessage
import duit.server.infrastructure.external.llm.ChatRequest
import duit.server.infrastructure.external.llm.ChatRole
import duit.server.infrastructure.external.llm.ChatStreamListener
import duit.server.infrastructure.external.llm.FinishReason
import duit.server.infrastructure.external.llm.LlmCancellation
import duit.server.infrastructure.external.llm.LlmClient
import duit.server.infrastructure.external.llm.LlmErrorKind
import duit.server.infrastructure.external.llm.LlmException
import duit.server.infrastructure.external.llm.LlmPurpose
import duit.server.infrastructure.external.llm.ToolCall
import duit.server.infrastructure.external.llm.ToolChoice
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.event.ContextClosedEvent
import org.springframework.context.event.EventListener
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionTemplate
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** 차례 하나를 돌리는 데 필요한 것 (요청 스레드에서 검증을 마친 값만) */
class TurnJob(
    val scope: AssistantUserScope,
    val turnId: Long,
    val userText: String,
    val screen: AssistantScreenContext?,
    val sentAt: LocalDateTime,
    /** 사용량을 셀 날짜 (예약한 날) */
    val usageDate: LocalDate,
    val channel: TurnChannel,
    /** 질문 앞에 붙인 [위젯 입력] (차례에도 저장했다) */
    val widgetNote: String? = null,
    /** 이 차례가 대화에 남으면 비서에게 알린 것으로 표시할 위젯 입력 (id → revision) */
    val reportedInputs: Map<Long, Int> = emptyMap(),
)

/**
 * 비서의 한 차례: 모델 호출 → 도구 실행 → 다시 모델 … → 답. 결과를 채널로 흘리고 끝나면 저장한다.
 *
 * - 모델 호출은 한 차례에 [AssistantProperties.Limits.maxModelCallsPerTurn] 번까지. 마지막 호출은 도구 없이 답만 하게 한다 ([AssistantPrompts.FINAL_ANSWER_NOTE]).
 * - 호출 전마다 프롬프트가 창([AssistantProperties.Context.promptBudget]) 안에 드는지 본다. 넘치면 이번 차례의 오래된 도구 결과를 줄이고,
 *   그래도 넘치면 지난 대화를 모두 요약으로 접고, 그래도 넘치면 도구를 끊고 답만 받는다 (그래도 넘치면 그대로 보낸다 — 답이 먼저다).
 * - 답 글은 출력 검사(시스템 프롬프트·모델명 유출)를 거쳐 나가고, 이미지·외부 링크는 지운다.
 * - 사용자에게 보일 도구 인자(위젯·기억 등)도 같은 검사를 거친다.
 * - 아무것도 보여 주지 못하고 실패한 차례와, 답을 줄 수 없다고 답한 차례는 하루 한도에서 돌려준다. 든 비용은 멈추거나 실패해도 적는다.
 * - 도구가 사용자에게 먼저 물으면([ToolTurnOutput.askAndWait]) 거기서 멈춘다. 사용자가 좋다고 하면 같은 차례를 처음부터 다시 돌린다.
 * - 근무표를 본 차례는 보기 전까지만 다음 대화에 남긴다 ([withoutDuties]).
 */
@Component
class AssistantRunner(
    private val llmClient: LlmClient,
    private val registry: AssistantToolRegistry,
    private val assembler: AssistantContextAssembler,
    private val compactor: AssistantCompactor,
    private val usageService: AssistantUsageService,
    private val threadService: AssistantThreadService,
    private val actionService: AssistantActionService,
    private val turnRepository: AssistantTurnRepository,
    private val widgetInputRepository: AssistantWidgetInputRepository,
    private val tokenEstimator: TokenEstimator,
    private val objectMapper: ObjectMapper,
    private val transactionTemplate: TransactionTemplate,
    private val properties: AssistantProperties,
    private val clock: AssistantClock,
    private val discordService: DiscordService,
    prompts: AssistantPrompts,
    @Qualifier(AssistantConfig.TURN_EXECUTOR) private val executor: TaskExecutor,
) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val outputGuard = AssistantOutputGuard(prompts.secretText)

    /** 지난 질문의 생각도 보낼지 (공급자가 요구하면 켠다) */
    private val pastReasoning = AtomicBoolean(properties.context.keepPastReasoning)
    private val active = AtomicInteger()
    private val lastAlertAt = ConcurrentHashMap<String, Long>()

    @Volatile
    private var drainDeadlineNanos = Long.MAX_VALUE

    val activeTurns: Int get() = active.get()

    /** @throws org.springframework.core.task.TaskRejectedException 차례를 돌릴 자리가 없다 */
    fun submit(job: TurnJob) {
        executor.execute { run(job) }
    }

    private fun run(job: TurnJob) {
        active.incrementAndGet()
        try {
            val turn = TurnRun(job)
            val outcome = try {
                execute(turn)
            } catch (stop: TurnStopped) {
                keepPartial(turn)
                stopOutcome(turn, stop.reason)
            } catch (e: LlmException) {
                keepPartial(turn)
                failureOutcome(turn, e)
            } catch (e: Throwable) {
                // 스택이 넘친 것 같은 Error 도 여기서 끝낸다. 놓치면 차례가 끝나지 않아 잠금이 풀리지 않는다
                keepPartial(turn)
                log.error("AI 비서 차례 실패: turn={}", job.turnId, e)
                alert("INTERNAL", "차례 처리 중 예외: ${e.javaClass.simpleName}")
                turn.channel.addNotice("error", "ASSISTANT_FAILED", FAILED_TEXT)
                Outcome(AssistantTurnStatus.FAILED, "INTERNAL")
            }
            finish(turn, outcome)
        } catch (e: Throwable) {
            log.error("AI 비서 차례를 마무리하지 못했습니다: turn={}", job.turnId, e)
        } finally {
            // 제대로 끝났으면 아무 일도 하지 않는다. 어디서 실패했든 사용자가 다음 질문을 할 수 있게 한다
            if (!job.channel.isFinished) abandon(job)
            active.decrementAndGet()
        }
    }

    private fun abandon(job: TurnJob) {
        step("release", job) { threadService.release(job.scope.userId, job.channel.runToken) }
        job.channel.finish(
            AssistantTurnStatus.FAILED,
            "error",
            objectMapper.createObjectNode().put("code", "ASSISTANT_FAILED").put("message", FAILED_TEXT),
        )
    }

    private fun execute(turn: TurnRun): Outcome {
        turn.channel.status("생각하고 있어요")
        turn.conversation = prepare(turn)
        var calls = 0
        var lengthRetried = false
        var reasoningRetried = false
        var contextRetried = false
        while (calls < properties.limits.maxModelCallsPerTurn) {
            checkStop(turn)
            fit(turn)
            val final = turn.forceFinal || calls == properties.limits.maxModelCallsPerTurn - 1
            val completion = try {
                call(turn, if (final) ToolChoice.NONE else ToolChoice.AUTO)
            } catch (e: LlmException) {
                when {
                    e.kind == LlmErrorKind.CONTEXT_TOO_LONG && !contextRetried && !e.afterVisibleOutput -> {
                        contextRetried = true
                        log.warn("AI 비서 프롬프트가 공급자 창을 넘었습니다. 지난 대화를 접고 다시 보냅니다: turn={}", turn.job.turnId)
                        foldEverything(turn)
                        shrinkToolResults(turn, keepLast = 0)
                        turn.forceFinal = true
                        continue
                    }
                    e.kind == LlmErrorKind.BAD_REQUEST && !reasoningRetried && !e.afterVisibleOutput &&
                        e.message.orEmpty().contains("reasoning", ignoreCase = true) -> {
                        reasoningRetried = true
                        val include = !pastReasoning.get()
                        pastReasoning.set(include)
                        log.warn("공급자가 생각(reasoning) 전달 방식을 거절했습니다. 지난 생각 포함={} 로 바꿔 다시 보냅니다", include)
                        turn.conversation = assembler.load(turn.userId, turn.job.turnId, include)
                        continue
                    }
                    else -> throw e
                }
            }
            calls++
            val step = absorb(turn, completion, final)
            when (step) {
                Step.CONTINUE -> Unit
                Step.DONE -> return Outcome(AssistantTurnStatus.COMPLETED, turn.errorCode)
                Step.RETRY_SHORT -> {
                    if (lengthRetried) return emptyAnswer(turn)
                    lengthRetried = true
                    turn.forceFinal = true
                    turn.reasoningEffort = properties.llm.maintenanceReasoningEffort
                }
                Step.EMPTY -> return emptyAnswer(turn)
            }
        }
        // 호출을 다 썼는데도 도구를 부르고 있었다 (마지막 호출은 도구 없이 하니 보통 오지 않는다)
        if (!turn.channel.hasVisibleOutput()) return emptyAnswer(turn)
        return Outcome(AssistantTurnStatus.COMPLETED, turn.errorCode)
    }

    /** 이번 질문 전까지의 대화를 읽는다. 창에 들지 않으면 먼저 접는다 */
    private fun prepare(turn: TurnRun): AssistantContextAssembler.Conversation {
        var conversation = assembler.load(turn.userId, turn.job.turnId, pastReasoning.get())
        val budget = budget()
        if (conversation.tokens + turn.userTokens > budget && conversation.retainedTurns > 0) {
            turn.channel.status("앞의 대화를 정리하고 있어요")
            compactor.compactNow(turn.userId, turn.job.usageDate, properties.context.retainRecentTokens, MIN_KEEP_TURNS)
            conversation = assembler.load(turn.userId, turn.job.turnId, pastReasoning.get())
            if (conversation.tokens + turn.userTokens > budget && conversation.retainedTurns > 0) {
                compactor.compactNow(turn.userId, turn.job.usageDate, 0, 0)
                conversation = assembler.load(turn.userId, turn.job.turnId, pastReasoning.get())
            }
            turn.channel.status("생각하고 있어요")
        }
        return conversation
    }

    /** 모델 호출 전에 창에 맞춘다 */
    private fun fit(turn: TurnRun) {
        val budget = budget()
        if (turn.promptTokens() <= budget) return
        shrinkToolResults(turn, keepLast = KEEP_RECENT_TOOL_RESULTS)
        if (turn.promptTokens() <= budget) return
        if (turn.conversation.retainedTurns > 0) {
            foldEverything(turn)
            if (turn.promptTokens() <= budget) return
        }
        shrinkToolResults(turn, keepLast = 0)
        if (turn.promptTokens() > budget) {
            log.warn("AI 비서 프롬프트가 예산을 넘은 채로 보냅니다: turn={}, tokens={}, budget={}", turn.job.turnId, turn.promptTokens(), budget)
        }
        // 더 키우지 않는다: 이번 호출로 답을 마친다
        turn.forceFinal = true
    }

    private fun foldEverything(turn: TurnRun) {
        if (turn.conversation.retainedTurns == 0) return
        turn.channel.status("앞의 대화를 정리하고 있어요")
        compactor.compactNow(turn.userId, turn.job.usageDate, 0, 0)
        turn.conversation = assembler.load(turn.userId, turn.job.turnId, pastReasoning.get())
    }

    /** 이번 차례의 오래된 도구 결과를 앞부분만 남기고 줄인다 (최근 [keepLast] 개는 그대로) */
    private fun shrinkToolResults(turn: TurnRun, keepLast: Int) {
        val toolIndexes = turn.messages.indices.filter { turn.messages[it].role == ChatRole.TOOL }
        toolIndexes.dropLast(keepLast).forEach { index ->
            val message = turn.messages[index]
            val content = message.content.orEmpty()
            if (content.length <= SHRUNK_TOOL_RESULT_CHARS * 2) return@forEach
            val shrunk = objectMapper.createObjectNode()
                .put("note", "앞에서 받은 긴 결과라 줄였습니다. 자세한 내용이 필요하면 다시 부르세요")
                .put("preview", content.take(SHRUNK_TOOL_RESULT_CHARS))
            turn.messages[index] = message.copy(content = objectMapper.writeValueAsString(shrunk))
        }
    }

    private fun call(turn: TurnRun, toolChoice: ToolChoice): Called {
        turn.channel.closeText()
        turn.streaming = true
        val stream = outputGuard.stream(turn::said)
        val finalNote = if (toolChoice == ToolChoice.NONE) listOf(FINAL_ANSWER) else emptyList()
        val messages = turn.conversation.messages + turn.userMessage + turn.messages + finalNote
        val estimated = turn.promptTokens()
        val request = ChatRequest(
            messages = messages,
            tools = registry.definitions,
            toolChoice = toolChoice,
            reasoningEffort = turn.reasoningEffort,
            maxCompletionTokens = properties.llm.maxCompletionTokens,
            purpose = LlmPurpose.TURN,
            endUserTag = endUserTag(turn.userId),
        )
        var thinking = false
        val listener = object : ChatStreamListener {
            override fun onReasoningDelta(text: String) {
                if (!thinking) {
                    thinking = true
                    turn.channel.status("생각하고 있어요")
                }
            }

            override fun onContentDelta(text: String) {
                val released = stream.accept(text)
                if (released.isNotEmpty()) turn.channel.appendText(released)
            }

            override fun onToolCallStarted(name: String) {
                turn.channel.status(registry.status(name, null))
            }

            override fun onRetry(attempt: Int) {
                thinking = false
                turn.channel.status("다시 연결하고 있어요")
            }
        }
        val meter = ModelCallMeter(estimated, usageService, tokenEstimator, listener)
        val completion = try {
            llmClient.complete(request, meter, LlmCancellation { stream.blocked || stopReason(turn) != null })
        } catch (e: LlmException) {
            turn.usage += meter.failed(e)
            if (e.kind == LlmErrorKind.CANCELLED) {
                if (stream.blocked) return Called(null, stream, blocked = true)
                throw TurnStopped(stopReason(turn) ?: StopReason.USER)
            }
            throw e
        }
        turn.usage += meter.completed(completion.usage)
        completion.usage?.let { tokenEstimator.calibrate(estimated, it.promptTokens) }
        val tail = stream.finish()
        if (tail.isNotEmpty()) turn.channel.appendText(tail)
        turn.streaming = false
        return Called(completion, stream, blocked = stream.blocked)
    }

    /**
     * 답을 쓰다 멈췄다(사용자 멈춤·시간 초과·연결 오류). 사용자가 본 데까지를 비서 메시지로 남겨 다음 대화가 이어지게 한다.
     */
    private fun keepPartial(turn: TurnRun) {
        if (!turn.streaming) return
        turn.streaming = false
        val shown = AssistantTextSanitizer.clean(turn.channel.openText())
        if (shown.isNotBlank()) turn.messages.add(ChatMessage(ChatRole.ASSISTANT, content = shown))
    }

    /** 모델 답을 받아들인다: 글을 다듬어 남기고, 도구를 부르면 실행한다 */
    private fun absorb(turn: TurnRun, called: Called, final: Boolean): Step {
        turn.streaming = false
        if (called.blocked) {
            turn.channel.replaceOpenText(AssistantOutputGuard.REFUSAL)
            turn.messages.add(ChatMessage(ChatRole.ASSISTANT, content = AssistantOutputGuard.REFUSAL))
            turn.errorCode = "OUTPUT_BLOCKED"
            log.warn("AI 비서 출력 검사가 답을 막았습니다: turn={}", turn.job.turnId)
            return Step.DONE
        }
        val completion = called.completion!!
        val raw = called.stream.text
        val text = AssistantTextSanitizer.clean(raw)
        // 이미지·링크·HTML 을 지웠으면 화면의 글도 바꾼다
        if (raw.isNotBlank() && text != raw.trim()) turn.channel.replaceOpenText(text)
        // 도구 없이 답하라고 했는데 도구를 부르면 부르지 않는다
        val toolCalls = if (final) emptyList() else completion.message.toolCalls
        val assistant = ChatMessage(
            role = ChatRole.ASSISTANT,
            content = text.ifBlank { null },
            reasoningContent = completion.message.reasoningContent,
            toolCalls = toolCalls,
        )
        if (toolCalls.isEmpty()) {
            if (text.isBlank()) {
                // 길어서 잘렸거나, 도구 없이 답하라는데 도구를 부르느라 답이 없으면 짧게 한 번 더 받는다
                val calledTool = called.stream.cut || completion.message.toolCalls.isNotEmpty()
                return if (completion.finishReason == FinishReason.LENGTH || calledTool) Step.RETRY_SHORT else Step.EMPTY
            }
            turn.messages.add(assistant)
            when (completion.finishReason) {
                FinishReason.LENGTH -> turn.channel.addNotice("info", "ASSISTANT_TRUNCATED", "답이 길어 여기까지만 보여 드려요. 이어서 듣고 싶으면 \"계속\"이라고 말해 주세요.")
                FinishReason.CONTENT_FILTER -> turn.channel.addNotice("warning", "ASSISTANT_FILTERED", "이 부분은 답할 수 없어요.")
                else -> Unit
            }
            return Step.DONE
        }
        turn.messages.add(assistant)
        runTools(turn, toolCalls)
        if (!turn.waiting) return Step.CONTINUE
        turn.messages.add(ChatMessage(ChatRole.ASSISTANT, content = "(사용자에게 묻고 대답을 기다린다)"))
        turn.errorCode = AssistantTurn.WAITING
        return Step.DONE
    }

    private fun runTools(turn: TurnRun, calls: List<ToolCall>) {
        val context = ToolContext(turn.job.scope, turn.job.turnId, clock.now(), turn.output, afterDuties = turn.readsDuties)
        calls.forEachIndexed { index, call ->
            val content = when {
                stopReason(turn) != null -> error("사용자가 멈춰서 실행하지 않았습니다")
                turn.waiting -> error("사용자에게 먼저 물어보느라 실행하지 않았습니다")
                index >= MAX_TOOL_CALLS_PER_MESSAGE -> error("도구는 한 번에 ${MAX_TOOL_CALLS_PER_MESSAGE}개까지 부를 수 있습니다. 나머지는 다음에 부르세요")
                call.name !in registry.readOnlyNames && outputGuard.violates(writtenText(call.arguments), turn::said) -> {
                    log.warn("AI 비서 도구 인자가 출력 검사에 걸렸습니다: turn={}, tool={}", turn.job.turnId, call.name)
                    error(REFUSED_CONTENT)
                }
                else -> {
                    turn.channel.status(registry.status(call.name, call.arguments))
                    val execution = registry.execute(call.name, call.arguments, context)
                    if (execution.fromDuties) turn.dutyCalls += call.id
                    execution.content
                }
            }
            turn.messages.add(ChatMessage(ChatRole.TOOL, content = content, toolCallId = call.id))
        }
        turn.channel.status("생각하고 있어요")
    }

    /**
     * 도구 인자에서 모델이 쓴 글만 모은다. JSON 을 그대로 보면 위젯을 만드는 데 쓰는 이름들("type", "bind" …)이 지시문의 형식 설명과 겹쳐
     * 멀쩡한 위젯이 막히고, 글자를 유니코드 이스케이프로 쓰면 지나친다
     */
    private fun writtenText(arguments: String): String {
        val root = runCatching { objectMapper.readTree(arguments) }.getOrNull() ?: return arguments
        val texts = mutableListOf<String>()
        fun visit(node: JsonNode) {
            if (node.isTextual) texts += node.textValue() else node.forEach(::visit)
        }
        visit(root)
        return texts.joinToString("\n")
    }

    private fun emptyAnswer(turn: TurnRun): Outcome {
        val visible = turn.channel.hasVisibleOutput()
        turn.channel.addNotice("error", "ASSISTANT_EMPTY", if (visible) "답을 끝까지 만들지 못했어요." else EMPTY_TEXT)
        return Outcome(if (visible) AssistantTurnStatus.COMPLETED else AssistantTurnStatus.FAILED, EMPTY_ANSWER)
    }

    private fun stopOutcome(turn: TurnRun, reason: StopReason): Outcome = when (reason) {
        StopReason.USER -> Outcome(AssistantTurnStatus.CANCELLED, "CANCELLED")
        StopReason.DEADLINE -> {
            turn.channel.addNotice("info", "ASSISTANT_TIMEOUT", "답이 너무 오래 걸려 여기서 멈췄어요. 질문을 나눠서 물어봐 주세요.")
            Outcome(if (turn.channel.hasVisibleOutput()) AssistantTurnStatus.COMPLETED else AssistantTurnStatus.FAILED, "TIMEOUT")
        }
        StopReason.SHUTDOWN -> {
            turn.channel.addNotice("warning", "ASSISTANT_INTERRUPTED", "서버 점검으로 답이 끊겼어요. 다시 보내 주세요.")
            Outcome(AssistantTurnStatus.INTERRUPTED, "SHUTDOWN")
        }
    }

    private fun failureOutcome(turn: TurnRun, e: LlmException): Outcome {
        when {
            e.kind.blocksProvider -> {
                usageService.blockProvider(e.kind, e.retryAfter)
                turn.channel.addNotice("error", "ASSISTANT_UNAVAILABLE", UNAVAILABLE_TEXT)
            }
            e.kind == LlmErrorKind.CONTEXT_TOO_LONG ->
                turn.channel.addNotice("error", "ASSISTANT_CONTEXT_TOO_LONG", "대화가 너무 길어져 답하지 못했어요. 질문을 나눠서 다시 보내 주세요.")
            e.kind == LlmErrorKind.BAD_REQUEST || e.kind == LlmErrorKind.MALFORMED -> {
                log.error("AI 비서 모델 요청 오류({}): turn={}, status={}, message={}", e.kind, turn.job.turnId, e.status, e.message)
                alert(e.kind.name, "모델 요청 오류: status=${e.status}, ${e.message?.take(300)}")
                turn.channel.addNotice("error", "ASSISTANT_FAILED", FAILED_TEXT)
            }
            else -> {
                log.warn("AI 비서 모델 호출 실패({}): turn={}, status={}", e.kind, turn.job.turnId, e.status)
                turn.channel.addNotice("error", "ASSISTANT_FAILED", FAILED_TEXT)
            }
        }
        val status = if (turn.channel.hasVisibleOutput()) AssistantTurnStatus.COMPLETED else AssistantTurnStatus.FAILED
        return Outcome(status, "LLM_${e.kind.name}")
    }

    /** 저장하고, 쓴 만큼 기록하고, 잠금을 풀고, 스트림을 닫는다. 한 단계가 실패해도 다음 단계는 한다 */
    private fun finish(turn: TurnRun, outcome: Outcome) {
        val job = turn.job
        val visible = turn.channel.hasVisibleOutput()
        if (outcome.status == AssistantTurnStatus.COMPLETED) {
            if (turn.uncounted || turn.waiting) step("uncounted", job) {
                // 묻기만 한 차례는 아직 답한 것이 아니라 조용히 뺀다. 이어서 답할 때 센다
                val left = usageService.leaveUncounted(turn.userId, job.usageDate)
                if (left && !turn.waiting) turn.channel.addNotice("info", "ASSISTANT_NOT_COUNTED", NOT_COUNTED_TEXT)
            }
            if (turn.suggestions.isNotEmpty()) turn.channel.addSuggestions(turn.suggestions)
        }
        val messages = wellFormed(turn.messages).let { if (turn.readsDuties) withoutDuties(it, turn.dutyCalls) else it }
        val stored = messages.takeIf { it.isNotEmpty() && (visible || outcome.status == AssistantTurnStatus.COMPLETED) }
        val tokenEstimate = stored?.let { assembler.estimateTurn(turn.userMessage, it) } ?: 0
        val parts = turn.channel.parts()
        step("save", job) {
            transactionTemplate.executeWithoutResult {
                turnRepository.findOwned(turn.userId, job.turnId)?.finish(
                    status = outcome.status,
                    messagesJson = stored?.let { objectMapper.writeValueAsString(ChatMessage.listToJson(it, objectMapper)) },
                    partsJson = objectMapper.writeValueAsString(TurnParts.toJson(parts, objectMapper)),
                    tokenEstimate = tokenEstimate,
                    usage = turn.usage,
                    errorCode = outcome.errorCode,
                    now = clock.now(),
                    readsDuties = turn.readsDuties,
                )
                // 다음 대화에 이 차례(와 질문 앞의 [위젯 입력])가 남는다: 알린 값은 다시 붙이지 않는다. 묻고 멈춘 차례는 이어서 답할 때 다시 붙인다
                if (stored != null && !turn.waiting) job.reportedInputs.forEach { (id, revision) -> widgetInputRepository.markReported(turn.userId, id, revision) }
            }
        }
        step("usage", job) {
            val answered = outcome.status == AssistantTurnStatus.COMPLETED && !turn.waiting
            usageService.record(turn.userId, job.usageDate, turn.usage, completedMessages = if (answered) 1 else 0)
        }
        if (!visible && outcome.status != AssistantTurnStatus.COMPLETED) step("refund", job) {
            // 멈춘 질문과 빈 답은 사용자가 얼마든지 만들 수 있다
            val byUser = outcome.status == AssistantTurnStatus.CANCELLED || outcome.errorCode == EMPTY_ANSWER
            if (byUser) usageService.leaveUncounted(turn.userId, job.usageDate) else usageService.refund(turn.userId, job.usageDate)
        }
        step("release", job) { threadService.release(turn.userId, turn.channel.runToken) }
        val done = objectMapper.createObjectNode().put("turnId", job.turnId).put("status", outcome.status.name)
        step("quota", job) { done.set<ObjectNode>("quota", quotaJson(turn.userId)) }
        turn.channel.finish(outcome.status, "done", done)
        if (stored != null) {
            step("compaction", job) { compactor.scheduleIfDue(turn.userId, job.usageDate, turn.conversation.tokens + tokenEstimate) }
        }
        log.info(
            "AI 비서 차례 종료: turn={}, status={}, calls={}, prompt={}, cached={}, completion={}, costMicros={}, elapsedMs={}",
            job.turnId, outcome.status, turn.usage.modelCalls, turn.usage.promptTokens, turn.usage.cachedTokens,
            turn.usage.completionTokens, turn.usage.costMicros, (System.nanoTime() - turn.startedNanos) / 1_000_000,
        )
    }

    fun quotaJson(userId: Long): ObjectNode {
        val quota = usageService.quota(userId)
        return objectMapper.createObjectNode()
            .put("limit", quota.limit)
            .put("used", quota.used)
            .put("remaining", quota.remaining)
            .put("resetsAt", quota.resetsAt.toString())
    }

    /**
     * 다음 프롬프트에 넣을 수 있는 모양으로 맞춘다: 도구 호출마다 결과가 있고, 마지막은 비서의 글이다.
     * 중간에 멈춘 차례도 다음 대화에서 공급자가 거절하지 않게 한다.
     */
    private fun wellFormed(messages: List<ChatMessage>): List<ChatMessage> {
        if (messages.isEmpty()) return messages
        val result = messages.toMutableList()
        val answered = result.filter { it.role == ChatRole.TOOL }.mapNotNull { it.toolCallId }.toSet()
        val lastAssistant = result.indexOfLast { it.role == ChatRole.ASSISTANT }
        if (lastAssistant >= 0) {
            val missing = result[lastAssistant].toolCalls.filter { it.id !in answered }
            missing.forEach { result.add(ChatMessage(ChatRole.TOOL, content = error("중단되어 실행하지 않았습니다"), toolCallId = it.id)) }
        }
        if (result.last().role != ChatRole.ASSISTANT || result.last().toolCalls.isNotEmpty()) {
            result.add(ChatMessage(ChatRole.ASSISTANT, content = "(답을 마치지 못하고 멈췄다)"))
        }
        return result
    }

    /**
     * 근무표를 본 차례를 다음 대화에 남길 모양으로 줄인다: 처음 보기 전까지는 그대로 두고, 본 결과와 그 뒤에 한 말은 뺀다.
     * 뒤에 한 말에는 근무표에서 나온 것이 섞여 있다. 남기면 다음 답이 옮겨 쓰고, 옮긴 답은 읽기를 꺼도 지난 대화와 요약에 남는다
     */
    private fun withoutDuties(messages: List<ChatMessage>, dutyCalls: Set<String>): List<ChatMessage> {
        val firstRead = messages.indexOfFirst { message -> message.toolCalls.any { it.id in dutyCalls } }
        val results = messages.drop(firstRead + 1).takeWhile { it.role == ChatRole.TOOL }
            .map { if (it.toolCallId in dutyCalls) it.copy(content = GetMyDutiesTool.RESULT_IN_HISTORY) else it }
        return messages.take(firstRead + 1) + results + ChatMessage(ChatRole.ASSISTANT, content = GetMyDutiesTool.ANSWER_IN_HISTORY)
    }

    private fun checkStop(turn: TurnRun) {
        stopReason(turn)?.let { throw TurnStopped(it) }
    }

    private fun stopReason(turn: TurnRun): StopReason? {
        val now = System.nanoTime()
        return when {
            turn.channel.cancelRequested.get() -> StopReason.USER
            now > drainDeadlineNanos -> StopReason.SHUTDOWN
            now > turn.deadlineNanos -> StopReason.DEADLINE
            else -> null
        }
    }

    private fun budget() = properties.context.promptBudget(properties.llm.maxCompletionTokens)

    private fun error(message: String) = objectMapper.writeValueAsString(objectMapper.createObjectNode().put("error", message))

    /** 게이트웨이에 보낼 가명 (실제 사용자 ID 를 보내지 않는다). 비밀 값이 없으면 보내지 않는다 */
    private fun endUserTag(userId: Long): String? {
        val salt = properties.llm.userIdSalt.takeIf(String::isNotBlank) ?: return null
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")) }
        return HexFormat.of().formatHex(mac.doFinal(userId.toString().toByteArray(StandardCharsets.UTF_8))).take(END_USER_TAG_LENGTH)
    }

    private fun alert(kind: String, detail: String) {
        val now = System.nanoTime()
        val last = lastAlertAt[kind]
        if (last != null && now - last < ALERT_INTERVAL_NANOS) return
        lastAlertAt[kind] = now
        discordService.sendAssistantAlert("AI 비서 오류 ($kind)", detail)
    }

    private inline fun step(name: String, job: TurnJob, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            log.error("AI 비서 차례 마무리 실패({}): turn={}", name, job.turnId, e)
        }
    }

    /**
     * 서버가 내려가기 시작했다. 웹 서버의 우아한 종료는 열린 SSE 가 닫히길 기다리므로(최대 30초), 그보다 먼저 차례에 마감을 건다.
     * 그래야 차례가 끝나며 SSE 가 닫히고, 컨테이너가 강제 종료되기 전에 저장까지 마친다
     */
    @EventListener(ContextClosedEvent::class)
    fun beginDrain() {
        if (drainDeadlineNanos == Long.MAX_VALUE) drainDeadlineNanos = System.nanoTime() + properties.run.shutdownGrace.toNanos()
    }

    /** 서버가 내려간다: 도는 차례에 시간을 조금 주고, 넘으면 끊어 받은 데까지 저장한다 */
    override fun destroy() {
        beginDrain()
        val waitUntil = drainDeadlineNanos + SHUTDOWN_SAVE_NANOS
        while (active.get() > 0 && System.nanoTime() < waitUntil) Thread.sleep(SHUTDOWN_POLL_MILLIS)
        if (active.get() > 0) log.warn("AI 비서 차례 {}개를 마무리하지 못하고 내려갑니다", active.get())
    }

    private inner class TurnRun(val job: TurnJob) {
        val userId = job.scope.userId
        val channel = job.channel
        val userMessage: ChatMessage = assembler.userMessage(job.userText, job.sentAt, job.screen, job.widgetNote)
        val userTokens = tokenEstimator.estimateMessage(userMessage)
        lateinit var conversation: AssistantContextAssembler.Conversation

        /** 이번 차례에 쌓인 비서·도구 메시지 (저장해 다음 프롬프트에 다시 넣는다) */
        val messages = mutableListOf<ChatMessage>()
        var usage = TurnUsage.ZERO
        var forceFinal = false
        var reasoningEffort: String = properties.llm.reasoningEffort
        var errorCode: String? = null

        /** 답을 줄 수 없는 질문이었다 */
        var uncounted = false

        /** 사용자에게 묻고 대답을 기다린다 */
        var waiting = false

        /** 근무표를 본 도구 호출들 */
        val dutyCalls = mutableSetOf<String>()
        val readsDuties: Boolean get() = dutyCalls.isNotEmpty()

        /** 답 아래에 붙일, 이어서 물을 만한 말 */
        var suggestions = emptyList<AssistantSuggestion>()

        /** 모델 답을 받는 중이다 (멈추면 받은 데까지 남긴다) */
        var streaming = false
        val startedNanos = System.nanoTime()
        val deadlineNanos = startedNanos + properties.run.streamTimeout.toNanos() - DEADLINE_MARGIN_NANOS
        var widgets = 0
        val output = object : ToolTurnOutput {
            override val hasRoomForWidget get() = widgets < MAX_WIDGETS_PER_TURN

            override fun emitWidget(widget: ObjectNode, fallbackText: String) {
                if (!hasRoomForWidget) throw ToolFailure("한 답에 위젯은 ${MAX_WIDGETS_PER_TURN}개까지입니다. 이미 띄운 위젯으로 답을 마치세요")
                // 식으로 이어 붙인 글은 인자만 봐서는 모른다. 화면에 보일 글로 한 번 더 본다 (서버가 채운 공고·행사 제목은 모델이 쓴 글이 아니다)
                val titles = widget.path("entities").map { it.path("title").asText().ifEmpty { it.path("name").asText() } }.filter(String::isNotBlank)
                if (outputGuard.violates(titles.fold(fallbackText) { text, title -> text.replace(title, " ") }, ::said)) {
                    log.warn("AI 비서 위젯이 출력 검사에 걸렸습니다: turn={}", job.turnId)
                    throw ToolFailure(REFUSED_CONTENT)
                }
                widgets++
                channel.addWidget(widget, fallbackText)
            }

            override fun emitConfirmation(text: String, actions: List<ConfirmAction>) = channel.addConfirm(text, actions)

            override fun askAndWait(text: String, yes: ConfirmAction, no: ConfirmAction) {
                // 묻는 카드만 보이게 도구를 부르기 전에 쓴 글은 지운다
                if (channel.openText().isNotBlank()) channel.replaceOpenText("")
                channel.addConfirm(text, listOf(yes), cancel = no)
                waiting = true
            }

            override fun mintAction(spec: ServerActionSpec): String = actionService.mint(job.scope, job.turnId, spec, clock.now())

            override fun leaveUncounted() {
                uncounted = true
            }

            override fun suggest(items: List<AssistantSuggestion>) {
                suggestions = items
            }
        }

        fun promptTokens(): Int = conversation.tokens + userTokens + tokenEstimator.estimateMessages(messages)

        /**
         * 지금까지 대화에 나온 글. 모델이 도구에 적은 말은 결과에 되돌아와도 모델이 꺼낸 말이라 따로 표시한다.
         * 스크립트 결과는 모델이 짠 코드가 만든 글이라 뺀다 (글자 코드로 이름을 조립할 수 있다)
         */
        fun said(): Sequence<SaidText> = sequence {
            var scripts = emptySet<String>()
            (conversation.messages + userMessage + messages).forEach { message ->
                if (message.role == ChatRole.ASSISTANT) {
                    scripts = message.toolCalls.filter { it.name == RunScriptTool.NAME }.map { it.id }.toSet()
                    message.toolCalls.forEach { yield(SaidText(writtenText(it.arguments), byModel = true)) }
                } else if (message.toolCallId !in scripts) {
                    yield(SaidText(message.content.orEmpty()))
                }
            }
        }
    }

    private class Called(val completion: ChatCompletion?, val stream: AssistantOutputGuard.Stream, val blocked: Boolean)

    private data class Outcome(val status: AssistantTurnStatus, val errorCode: String?)

    private enum class Step { CONTINUE, DONE, RETRY_SHORT, EMPTY }

    private enum class StopReason { USER, DEADLINE, SHUTDOWN }

    private class TurnStopped(val reason: StopReason) : RuntimeException(null, null, false, false)

    companion object {
        private const val EMPTY_ANSWER = "EMPTY_ANSWER"
        private val FINAL_ANSWER = ChatMessage(ChatRole.SYSTEM, content = AssistantPrompts.FINAL_ANSWER_NOTE)
        private const val REFUSED_CONTENT = "허용되지 않는 내용이 있어 실행하지 않았습니다"
        private const val MIN_KEEP_TURNS = 2
        private const val KEEP_RECENT_TOOL_RESULTS = 2
        private const val SHRUNK_TOOL_RESULT_CHARS = 600
        private const val MAX_TOOL_CALLS_PER_MESSAGE = 6
        private const val MAX_WIDGETS_PER_TURN = 4
        private const val END_USER_TAG_LENGTH = 24
        private const val SHUTDOWN_POLL_MILLIS = 200L
        private val SHUTDOWN_SAVE_NANOS = java.time.Duration.ofSeconds(4).toNanos()
        private val DEADLINE_MARGIN_NANOS = java.time.Duration.ofSeconds(10).toNanos()
        private val ALERT_INTERVAL_NANOS = java.time.Duration.ofMinutes(10).toNanos()

        const val UNAVAILABLE_TEXT = "앗.. 지금은 요청을 처리할 수 없어요. 잠시 후 다시 시도해 주세요."
        const val FAILED_TEXT = "앗.. 답을 만드는 중에 문제가 생겼어요. 잠시 후 다시 시도해 주세요."
        const val NOT_COUNTED_TEXT = "이 질문은 횟수에 넣지 않았어요."
        const val EMPTY_TEXT = "답을 만들지 못했어요. 질문을 조금 바꿔 다시 보내 주세요."
    }
}
