package duit.server.domain.assistant.support

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.TokenEstimator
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
import duit.server.infrastructure.external.llm.LlmUsage
import duit.server.infrastructure.external.llm.ToolCall
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 공급자를 부르지 않는 모델. 테스트가 차례마다 할 일을 순서대로 넣는다 (차례 호출과 압축 호출은 따로 줄을 선다).
 * 받은 요청을 모두 남겨 프롬프트 모양·크기를 확인할 수 있다.
 */
class ScriptedLlmClient : LlmClient {
    override val isConfigured = true

    val requests: MutableList<ChatRequest> = CopyOnWriteArrayList()
    private val turnSteps = ConcurrentLinkedQueue<Step>()
    private val compactionSteps = ConcurrentLinkedQueue<Step>()
    private val estimator = TokenEstimator(ObjectMapper())

    fun interface Step {
        fun run(request: ChatRequest, listener: ChatStreamListener, cancellation: LlmCancellation): ChatCompletion
    }

    fun reset() {
        requests.clear()
        turnSteps.clear()
        compactionSteps.clear()
    }

    fun then(step: Step) = apply { turnSteps.add(step) }

    fun thenCompaction(step: Step) = apply { compactionSteps.add(step) }

    fun turnRequests(): List<ChatRequest> = requests.filter { it.purpose == LlmPurpose.TURN }

    fun compactionRequests(): List<ChatRequest> = requests.filter { it.purpose == LlmPurpose.COMPACTION }

    override fun complete(request: ChatRequest, listener: ChatStreamListener, cancellation: LlmCancellation): ChatCompletion {
        requests.add(request)
        val queue = if (request.purpose == LlmPurpose.COMPACTION) compactionSteps else turnSteps
        val step = queue.poll() ?: if (request.purpose == LlmPurpose.COMPACTION) json("""{"summary":"- 요약"}""") else text("기본 답이에요.")
        val completion = step.run(request, listener, cancellation)
        // 실제 공급자처럼 프롬프트 크기를 알려 준다 (서버의 토큰 추정 보정이 엉뚱하게 흐르지 않게)
        return completion.copy(usage = completion.usage?.copy(promptTokens = promptTokens(request).toLong()))
    }

    /** 보정 없는 추정기로 센 요청 크기 */
    fun promptTokens(request: ChatRequest): Int = estimator.estimateMessages(request.messages) + estimator.estimateTools(request.tools)

    companion object {
        fun usage(prompt: Long = 2_000, cached: Long = 0, completion: Long = 100) =
            LlmUsage(prompt, cached, completion, reasoningTokens = 10, costUsd = BigDecimal("0.0002"))

        fun completion(message: ChatMessage, finish: FinishReason = FinishReason.STOP) =
            ChatCompletion(message, finish, usage(), "test-model", "gen-1", attempts = 1)

        /** 글로 답한다 (조각마다 스트림으로 흘린다) */
        fun text(vararg chunks: String, reasoning: String? = "생각") = Step { _, listener, _ ->
            reasoning?.let(listener::onReasoningDelta)
            chunks.forEach(listener::onContentDelta)
            completion(ChatMessage(ChatRole.ASSISTANT, content = chunks.joinToString(""), reasoningContent = reasoning))
        }

        /** 도구를 부른다 */
        fun tool(name: String, arguments: String, id: String = "call_${name}_${System.nanoTime()}") = Step { _, listener, _ ->
            listener.onReasoningDelta("도구를 써야겠다")
            listener.onToolCallStarted(name)
            completion(
                ChatMessage(ChatRole.ASSISTANT, reasoningContent = "도구를 써야겠다", toolCalls = listOf(ToolCall(id, name, arguments))),
                FinishReason.TOOL_CALLS,
            )
        }

        fun json(content: String) = Step { _, _, _ -> completion(ChatMessage(ChatRole.ASSISTANT, content = content)) }

        fun fail(kind: LlmErrorKind, message: String = "실패") = Step { _, _, _ -> throw LlmException(kind, message, status = 400) }

        /** 글을 조금 흘리고 멈춰 달라고 할 때까지 기다린다. [first] 가 비면 생각만 하고 글은 쓰지 않는다 */
        fun streamUntilCancelled(first: String, reasoning: String? = null) = Step { _, listener, cancellation ->
            reasoning?.let(listener::onReasoningDelta)
            if (first.isNotEmpty()) listener.onContentDelta(first)
            val deadline = System.nanoTime() + 10_000_000_000
            while (!cancellation.isCancelled()) {
                check(System.nanoTime() < deadline) { "멈춤 요청이 오지 않았다" }
                Thread.sleep(20)
            }
            throw LlmException(LlmErrorKind.CANCELLED, "취소", afterVisibleOutput = first.isNotEmpty())
        }
    }
}

@TestConfiguration
class ScriptedLlmConfig {
    @Bean
    @Primary
    fun scriptedLlmClient(): ScriptedLlmClient = ScriptedLlmClient()

    @Bean
    @Primary
    fun adjustableClock(): AdjustableClock = AdjustableClock()
}

/** 시각에 따라 답이 달라지는 것을 볼 때만 [fixed] 로 멈춘다. 쓰고 나면 null 로 되돌린다 */
class AdjustableClock : AssistantClock() {
    @Volatile
    var fixed: LocalDateTime? = null

    override fun now(): LocalDateTime = fixed ?: super.now()

    override fun today(): LocalDate = fixed?.toLocalDate() ?: super.today()
}
