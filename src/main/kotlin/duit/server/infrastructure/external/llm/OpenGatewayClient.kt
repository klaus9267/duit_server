package duit.server.infrastructure.external.llm

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.config.AssistantProperties
import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.net.ProxySelector
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * OpenGateway(OpenAI 호환 `/chat/completions`) 스트리밍 클라이언트.
 *
 * - 화면에 글이 나가기 전에 실패한 호출만 다시 보낸다 (같은 글이 두 번 나가지 않게). Retry-After 를 따르되 오래 기다리지 않는다.
 * - 스트림에서 [AssistantProperties.Llm.idleTimeout] 동안 아무것도 오지 않거나 전체 시간이 [AssistantProperties.Llm.requestTimeout] 을
 *   넘으면, 또는 사용자가 멈추면 감시 스레드가 연결을 닫는다.
 * - `[DONE]` 없이 끊긴 스트림은 실패다 (잘린 답을 끝난 답으로 쓰지 않는다).
 * - 대화 내용은 로그에 남기지 않는다.
 */
@Component
class OpenGatewayClient(
    private val properties: AssistantProperties,
    private val objectMapper: ObjectMapper,
) : LlmClient {
    private val log = LoggerFactory.getLogger(javaClass)
    private val llm get() = properties.llm

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(properties.llm.connectTimeout)
        .proxy(ProxySelector.getDefault())
        .build()

    private val watchdog: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "llm-watchdog").apply { isDaemon = true }
    }

    override val isConfigured: Boolean get() = llm.apiKey.isNotBlank()

    @PreDestroy
    fun shutdown() {
        watchdog.shutdownNow()
    }

    override fun complete(request: ChatRequest, listener: ChatStreamListener, cancellation: LlmCancellation): ChatCompletion {
        if (!isConfigured) throw LlmException(LlmErrorKind.AUTH, "LLM API 키가 없습니다")
        val body = objectMapper.writeValueAsString(buildBody(request))
        var attempt = 1
        while (true) {
            val started = System.nanoTime()
            try {
                return streamOnce(body, request, listener, cancellation, attempt).also {
                    log.info(
                        "LLM {} 완료: model={}, attempt={}, finish={}, prompt={}, cached={}, completion={}, reasoning={}, cost={}, {}ms",
                        request.purpose, it.model, attempt, it.finishReason, it.usage?.promptTokens, it.usage?.cachedTokens,
                        it.usage?.completionTokens, it.usage?.reasoningTokens, it.usage?.costUsd, elapsedMillis(started),
                    )
                }
            } catch (e: LlmException) {
                val canRetry = e.kind.retryable && !e.afterVisibleOutput && attempt <= llm.maxRetries && !cancellation.isCancelled()
                val wait = if (canRetry) retryDelay(e, attempt) else null
                log.warn(
                    "LLM {} 실패: kind={}, status={}, attempt={}, retry={}, {}ms — {}",
                    request.purpose, e.kind, e.status, attempt, wait != null, elapsedMillis(started), e.message,
                )
                if (wait == null) throw e
                sleepCancellable(wait, cancellation)
                attempt += 1
                listener.onRetry(attempt)
            }
        }
    }

    private fun buildBody(request: ChatRequest): ObjectNode = objectMapper.createObjectNode().apply {
        put("model", llm.model)
        val fallbacks = llm.fallbackModels.filter { it.isNotBlank() && it != llm.model }.take(MAX_FALLBACKS)
        if (fallbacks.isNotEmpty()) putArray("fallbacks").apply { fallbacks.forEach(::add) }
        set<JsonNode>("messages", ChatMessage.listToJson(request.messages, objectMapper))
        if (request.tools.isNotEmpty()) {
            putArray("tools").apply { request.tools.forEach { add(it.toJson(objectMapper)) } }
            put("tool_choice", request.toolChoice.wire)
            if (request.toolChoice != ToolChoice.NONE) put("parallel_tool_calls", true)
        }
        put("stream", true)
        putObject("stream_options").put("include_usage", true)
        request.reasoningEffort?.takeIf { it.isNotBlank() }?.let { put("reasoning_effort", it) }
        put("max_completion_tokens", request.maxCompletionTokens)
        if (request.jsonMode) putObject("response_format").put("type", "json_object")
        request.endUserTag?.let { put("user", it) }
    }

    private fun streamOnce(
        body: String,
        request: ChatRequest,
        listener: ChatStreamListener,
        cancellation: LlmCancellation,
        attempt: Int,
    ): ChatCompletion {
        if (cancellation.isCancelled()) throw LlmException(LlmErrorKind.CANCELLED, "사용자가 멈췄습니다")
        val httpRequest = HttpRequest.newBuilder(URI.create(llm.baseUrl.trimEnd('/') + "/chat/completions"))
            .timeout(llm.idleTimeout)
            .header("Authorization", "Bearer ${llm.apiKey}")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .apply { request.endUserTag?.let { header("x-opengateway-user-id", it) } }
            .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            .build()

        val response = awaitHeaders(httpRequest, cancellation)
        val status = response.statusCode()
        if (status !in 200..299) {
            val errorBody = response.body().use { it.readNBytes(MAX_ERROR_BODY_BYTES).toString(StandardCharsets.UTF_8) }
            throw classifyHttpError(status, errorBody, response.headers().firstValue("Retry-After").orElse(null))
        }
        return response.body().use { stream -> readStream(stream, listener, cancellation, attempt) }
    }

    private fun awaitHeaders(httpRequest: HttpRequest, cancellation: LlmCancellation): HttpResponse<InputStream> {
        val future = httpClient.sendAsync(httpRequest, HttpResponse.BodyHandlers.ofInputStream())
        val deadline = System.nanoTime() + llm.idleTimeout.toNanos()
        while (true) {
            if (cancellation.isCancelled()) {
                future.cancel(true)
                throw LlmException(LlmErrorKind.CANCELLED, "사용자가 멈췄습니다")
            }
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) {
                future.cancel(true)
                throw LlmException(LlmErrorKind.TIMEOUT, "응답 헤더를 ${llm.idleTimeout.seconds}초 안에 받지 못했습니다")
            }
            try {
                return future.get(minOf(remaining, POLL_NANOS), TimeUnit.NANOSECONDS)
            } catch (_: TimeoutException) {
                continue
            } catch (e: ExecutionException) {
                throw networkError(e.cause ?: e)
            } catch (e: CancellationException) {
                throw LlmException(LlmErrorKind.CANCELLED, "호출이 취소되었습니다", cause = e)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                future.cancel(true)
                throw LlmException(LlmErrorKind.CANCELLED, "호출이 중단되었습니다", cause = e)
            }
        }
    }

    private fun readStream(stream: InputStream, listener: ChatStreamListener, cancellation: LlmCancellation, attempt: Int): ChatCompletion {
        val state = StreamState()
        val lastActivity = AtomicLong(System.nanoTime())
        val startedAt = System.nanoTime()
        val abortReason = AtomicReference<LlmErrorKind?>(null)
        val guard = watchdog.scheduleAtFixedRate({
            val now = System.nanoTime()
            val reason = when {
                cancellation.isCancelled() -> LlmErrorKind.CANCELLED
                now - lastActivity.get() > llm.idleTimeout.toNanos() -> LlmErrorKind.TIMEOUT
                now - startedAt > llm.requestTimeout.toNanos() -> LlmErrorKind.TIMEOUT
                else -> null
            }
            if (reason != null && abortReason.compareAndSet(null, reason)) {
                runCatching { stream.close() }
            }
        }, WATCHDOG_PERIOD_MILLIS, WATCHDOG_PERIOD_MILLIS, TimeUnit.MILLISECONDS)

        try {
            val reader = BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8))
            val data = StringBuilder()
            while (!state.done) {
                val line = reader.readLine() ?: break
                lastActivity.set(System.nanoTime())
                when {
                    line.isEmpty() -> dispatch(data, state, listener)
                    line.startsWith(":") -> Unit
                    line.startsWith("data:") -> {
                        // 빈 줄 없이 이어 붙는 서버도 있어, 이미 완성된 데이터가 있으면 먼저 처리한다
                        if (data.isNotEmpty() && data.looksComplete()) dispatch(data, state, listener)
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(line.substring(DATA_PREFIX_LENGTH).removePrefix(" "))
                    }
                    else -> Unit
                }
            }
            if (!state.done) dispatch(data, state, listener)
        } catch (e: LlmException) {
            throw e
        } catch (e: IOException) {
            abortReason.get()?.let { throw abortError(it, state) }
            throw networkError(e, state.visibleOutput)
        } finally {
            guard.cancel(false)
        }
        abortReason.get()?.let { throw abortError(it, state) }
        return state.toCompletion(attempt)
    }

    private fun dispatch(data: StringBuilder, state: StreamState, listener: ChatStreamListener) {
        if (data.isEmpty()) return
        val payload = data.toString().trim()
        data.setLength(0)
        if (payload == DONE) {
            state.done = true
            return
        }
        val chunk = try {
            objectMapper.readTree(payload)
        } catch (e: IOException) {
            throw LlmException(LlmErrorKind.MALFORMED, "스트림 조각을 읽을 수 없습니다", afterVisibleOutput = state.visibleOutput, cause = e)
        }
        chunk.get("error")?.takeIf { it.isObject }?.let { error ->
            val status = error.path("status").asInt(0).takeIf { it > 0 } ?: error.path("code").asInt(0).takeIf { it in 400..599 }
            throw classifyError(status ?: 500, error, null, state.visibleOutput)
        }
        chunk.get("id")?.asText()?.takeIf { it.isNotBlank() }?.let { state.generationId = it }
        chunk.get("model")?.asText()?.takeIf { it.isNotBlank() }?.let { state.model = it }
        chunk.get("usage")?.takeIf { it.isObject }?.let { state.usage = parseUsage(it) }
        val choice = chunk.get("choices")?.firstOrNull() ?: return
        val delta = choice.get("delta") ?: choice.get("message")
        if (delta != null && delta.isObject) {
            (delta.textOrNull("reasoning_content") ?: delta.textOrNull("reasoning"))?.let {
                state.reasoning.append(it)
                listener.onReasoningDelta(it)
            }
            delta.textOrNull("content")?.let {
                state.content.append(it)
                state.visibleOutput = true
                listener.onContentDelta(it)
            }
            delta.get("tool_calls")?.takeIf { it.isArray }?.forEach { state.acceptToolCallDelta(it, listener) }
        }
        choice.textOrNull("finish_reason")?.let { state.finishReason = FinishReason.fromWire(it) }
    }

    private fun parseUsage(usage: JsonNode) = LlmUsage(
        promptTokens = usage.path("prompt_tokens").asLong(0),
        cachedTokens = usage.path("prompt_tokens_details").path("cached_tokens").asLong(0)
            .takeIf { it > 0 } ?: usage.path("prompt_cache_hit_tokens").asLong(0),
        completionTokens = usage.path("completion_tokens").asLong(0),
        reasoningTokens = usage.path("completion_tokens_details").path("reasoning_tokens").asLong(0),
        costUsd = usage.get("cost")?.takeIf { it.isNumber || it.isTextual }?.asText()?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 },
    )

    private fun classifyHttpError(status: Int, body: String, retryAfter: String?): LlmException {
        val error = runCatching { objectMapper.readTree(body) }.getOrNull()?.get("error")?.takeIf { it.isObject }
        return classifyError(status, error, parseRetryAfter(retryAfter), afterVisibleOutput = false)
    }

    private fun classifyError(status: Int, error: JsonNode?, retryAfter: Duration?, afterVisibleOutput: Boolean): LlmException {
        val code = error?.path("code")?.asText().orEmpty().lowercase()
        val type = error?.path("type")?.asText().orEmpty().lowercase()
        val message = error?.path("message")?.asText().orEmpty()
        val kind = when {
            status in 400..499 && (code == "context_length_exceeded" || CONTEXT_PATTERNS.any { message.lowercase().contains(it) }) ->
                LlmErrorKind.CONTEXT_TOO_LONG
            status == 401 || status == 403 -> LlmErrorKind.AUTH
            status == 402 || code in BALANCE_CODES || type in BALANCE_CODES -> LlmErrorKind.INSUFFICIENT_BALANCE
            code == "budget_exceeded" || type == "budget_exceeded" -> LlmErrorKind.BUDGET_EXCEEDED
            status == 429 -> LlmErrorKind.RATE_LIMITED
            status == 529 -> LlmErrorKind.OVERLOADED
            status == 408 || status == 504 -> LlmErrorKind.TIMEOUT
            status >= 500 -> LlmErrorKind.UNAVAILABLE
            else -> LlmErrorKind.BAD_REQUEST
        }
        val summary = listOf(code, type).filter(String::isNotBlank).joinToString("/").ifBlank { "status $status" }
        return LlmException(kind, "$summary: ${message.take(MAX_ERROR_MESSAGE)}", status, retryAfter, afterVisibleOutput)
    }

    private fun parseRetryAfter(value: String?): Duration? {
        val raw = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        raw.toLongOrNull()?.let { return Duration.ofSeconds(it.coerceAtLeast(0)) }
        return runCatching {
            Duration.between(ZonedDateTime.now(), ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)).coerceAtLeast(Duration.ZERO)
        }.getOrNull()
    }

    /** 다시 보낼 때까지 기다릴 시간. 공급자가 오래 기다리라고 하면 다시 보내지 않는다 (사용자를 붙잡지 않는다) */
    private fun retryDelay(e: LlmException, attempt: Int): Duration? {
        e.retryAfter?.let { return it.takeIf { wait -> wait <= MAX_RETRY_WAIT } }
        val base = BASE_BACKOFF_MILLIS shl (attempt - 1)
        return Duration.ofMillis(base + Random.nextLong(base / 2 + 1))
    }

    private fun sleepCancellable(wait: Duration, cancellation: LlmCancellation) {
        val until = System.nanoTime() + wait.toNanos()
        while (System.nanoTime() < until) {
            if (cancellation.isCancelled()) throw LlmException(LlmErrorKind.CANCELLED, "사용자가 멈췄습니다")
            try {
                Thread.sleep(minOf(TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime()).coerceAtLeast(1), POLL_MILLIS))
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw LlmException(LlmErrorKind.CANCELLED, "호출이 중단되었습니다", cause = e)
            }
        }
    }

    private fun abortError(reason: LlmErrorKind, state: StreamState) = when (reason) {
        LlmErrorKind.CANCELLED -> LlmException(LlmErrorKind.CANCELLED, "사용자가 멈췄습니다", afterVisibleOutput = state.visibleOutput)
        else -> LlmException(LlmErrorKind.TIMEOUT, "스트림이 제시간에 끝나지 않았습니다", afterVisibleOutput = state.visibleOutput)
    }

    private fun networkError(cause: Throwable, afterVisibleOutput: Boolean = false) = when (cause) {
        is LlmException -> cause
        is java.net.http.HttpTimeoutException -> LlmException(LlmErrorKind.TIMEOUT, "응답 시간 초과", afterVisibleOutput = afterVisibleOutput, cause = cause)
        else -> LlmException(LlmErrorKind.NETWORK, "연결 오류: ${cause.javaClass.simpleName}", afterVisibleOutput = afterVisibleOutput, cause = cause)
    }

    private fun elapsedMillis(startedNanos: Long) = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos)

    /** 스트림에서 모은 응답 */
    private class StreamState {
        val content = StringBuilder()
        val reasoning = StringBuilder()
        private val toolCalls = sortedMapOf<Int, ToolCallBuilder>()
        var finishReason: FinishReason? = null
        var usage: LlmUsage? = null
        var model: String? = null
        var generationId: String? = null
        var done = false
        var visibleOutput = false

        fun acceptToolCallDelta(delta: JsonNode, listener: ChatStreamListener) {
            val index = delta.path("index").asInt(toolCalls.size)
            val builder = toolCalls.getOrPut(index) { ToolCallBuilder() }
            delta.textOrNull("id")?.takeIf { builder.id == null }?.let { builder.id = it }
            val function = delta.get("function") ?: return
            function.textOrNull("name")?.takeIf { builder.name.isEmpty() }?.let {
                builder.name.append(it)
                listener.onToolCallStarted(it)
            }
            function.textOrNull("arguments")?.let {
                builder.arguments.append(it)
                listener.onToolArgumentsDelta(it)
            }
        }

        fun toCompletion(attempt: Int): ChatCompletion {
            val calls = toolCalls.values
                .filter { it.name.isNotEmpty() }
                .map { ToolCall(it.id ?: "call_${UUID.randomUUID().toString().take(12)}", it.name.toString(), it.arguments.toString().ifBlank { "{}" }) }
            // 끝 이유도 끝 표시([DONE])도 없이 끊긴 스트림은 잘린 답일 수 있어 쓰지 않는다.
            // 끝 이유는 왔는데 사용량 없이 끊겼으면 답은 쓰고 비용은 호출한 쪽이 추정한다 (usage = null)
            val reason = (finishReason ?: FinishReason.STOP.takeIf { done })
                ?.let { if (calls.isNotEmpty() && it == FinishReason.STOP) FinishReason.TOOL_CALLS else it }
                ?: throw LlmException(LlmErrorKind.INCOMPLETE, "스트림이 끝을 알리지 않고 끊겼습니다", afterVisibleOutput = visibleOutput)
            return ChatCompletion(
                message = ChatMessage(
                    role = ChatRole.ASSISTANT,
                    content = content.toString().takeIf { it.isNotEmpty() },
                    reasoningContent = reasoning.toString().takeIf { it.isNotEmpty() },
                    toolCalls = calls,
                ),
                finishReason = reason,
                usage = usage,
                model = model,
                generationId = generationId,
                attempts = attempt,
            )
        }
    }

    private class ToolCallBuilder {
        var id: String? = null
        val name = StringBuilder()
        val arguments = StringBuilder()
    }

    companion object {
        private const val DONE = "[DONE]"
        private const val DATA_PREFIX_LENGTH = 5
        private const val MAX_FALLBACKS = 2
        private const val MAX_ERROR_BODY_BYTES = 8_192
        private const val MAX_ERROR_MESSAGE = 300
        private const val WATCHDOG_PERIOD_MILLIS = 500L
        private const val POLL_MILLIS = 200L
        private val POLL_NANOS = TimeUnit.MILLISECONDS.toNanos(POLL_MILLIS)
        private const val BASE_BACKOFF_MILLIS = 800L
        private val MAX_RETRY_WAIT: Duration = Duration.ofSeconds(8)
        private val BALANCE_CODES = setOf("insufficient_quota", "insufficient_balance", "insufficient_credits", "payment_required")
        private val CONTEXT_PATTERNS = listOf(
            "context length", "context_length", "maximum context", "context window", "too many tokens", "prompt is too long",
        )

        private fun JsonNode.textOrNull(field: String): String? = get(field)?.takeIf { it.isTextual }?.asText()

        private fun StringBuilder.looksComplete(): Boolean = trimEnd().let { it.endsWith("}") || it.toString() == DONE }

        private fun String.toBigDecimalOrNull(): BigDecimal? = runCatching { BigDecimal(this) }.getOrNull()
    }
}
