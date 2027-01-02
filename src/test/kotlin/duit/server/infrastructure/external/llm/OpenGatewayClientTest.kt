package duit.server.infrastructure.external.llm

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import duit.server.domain.assistant.config.AssistantProperties
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

@DisplayName("OpenGateway 스트리밍 클라이언트")
class OpenGatewayClientTest {
    private val mapper = jacksonObjectMapper()
    private lateinit var server: HttpServer
    private val responders = ConcurrentLinkedQueue<(HttpExchange) -> Unit>()
    private val requests = CopyOnWriteArrayList<JsonNode>()
    private val headers = CopyOnWriteArrayList<Map<String, String>>()

    @BeforeEach
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            requests.add(mapper.readTree(exchange.requestBody.readAllBytes()))
            headers += exchange.requestHeaders.mapValues { it.value.first() }.mapKeys { it.key.lowercase() }
            val responder = responders.poll() ?: { it.respond(500, """{"error":{"message":"no responder"}}""") }
            try {
                responder(exchange)
            } catch (_: Exception) {
            } finally {
                exchange.close()
            }
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop(0)
    }

    private fun client(idleTimeout: Duration = Duration.ofSeconds(5), maxRetries: Int = 2, apiKey: String = "test-key") = OpenGatewayClient(
        AssistantProperties(
            llm = AssistantProperties.Llm(
                baseUrl = "http://127.0.0.1:${server.address.port}/v1",
                apiKey = apiKey,
                model = "deepseek/deepseek-v4.1-flash-eco",
                idleTimeout = idleTimeout,
                requestTimeout = Duration.ofSeconds(20),
                maxRetries = maxRetries,
            ),
        ),
        mapper,
    )

    private fun request(tools: Boolean = false) = ChatRequest(
        messages = listOf(ChatMessage.system("너는 듀잇 AI"), ChatMessage.user("안녕")),
        tools = if (tools) listOf(ToolDefinition("search_jobs", "채용 검색", mapper.createObjectNode().put("type", "object"))) else emptyList(),
        reasoningEffort = "high",
        maxCompletionTokens = 1000,
        endUserTag = "u_abc",
    )

    private fun HttpExchange.respond(status: Int, body: String, extraHeaders: Map<String, String> = emptyMap()) {
        extraHeaders.forEach { (k, v) -> responseHeaders.add(k, v) }
        responseHeaders.add("Content-Type", "application/json")
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.write(bytes)
    }

    private fun HttpExchange.stream(vararg events: String, pauseMillis: Long = 0) {
        responseHeaders.add("Content-Type", "text/event-stream")
        sendResponseHeaders(200, 0)
        events.forEach {
            responseBody.write("data: $it\n\n".toByteArray(StandardCharsets.UTF_8))
            responseBody.flush()
            if (pauseMillis > 0) Thread.sleep(pauseMillis)
        }
    }

    private fun delta(json: String, finish: String? = null) =
        """{"id":"gen-1","model":"deepseek/deepseek-v4.1-flash-eco","choices":[{"index":0,"delta":$json,"finish_reason":${finish?.let { "\"$it\"" } ?: "null"}}]}"""

    private val usage = """{"id":"gen-1","choices":[],"usage":{"prompt_tokens":1200,"completion_tokens":80,"prompt_tokens_details":{"cached_tokens":1000},"completion_tokens_details":{"reasoning_tokens":50},"cost":0.0000213}}"""

    @Test
    fun `생각과 답을 흘려보내고 사용량과 비용을 돌려준다`() {
        responders += {
            it.stream(
                delta("""{"role":"assistant","reasoning_content":"인사에 "}"""),
                delta("""{"reasoning_content":"답하자"}"""),
                delta("""{"content":"안녕하세요"}"""),
                delta("""{"content":"!"}""", finish = "stop"),
                usage,
                "[DONE]",
            )
        }
        val reasoning = StringBuilder()
        val content = StringBuilder()
        val listener = object : ChatStreamListener {
            override fun onReasoningDelta(text: String) { reasoning.append(text) }
            override fun onContentDelta(text: String) { content.append(text) }
        }

        val completion = client().complete(request(tools = true), listener)

        assertThat(completion.message.content).isEqualTo("안녕하세요!")
        assertThat(completion.message.reasoningContent).isEqualTo("인사에 답하자")
        assertThat(completion.finishReason).isEqualTo(FinishReason.STOP)
        assertThat(completion.usage!!.promptTokens).isEqualTo(1200)
        assertThat(completion.usage!!.cachedTokens).isEqualTo(1000)
        assertThat(completion.usage!!.reasoningTokens).isEqualTo(50)
        assertThat(completion.usage!!.costUsd).isEqualByComparingTo(BigDecimal("0.0000213"))
        assertThat(reasoning.toString()).isEqualTo("인사에 답하자")
        assertThat(content.toString()).isEqualTo("안녕하세요!")

        val body = requests.single()
        assertThat(body["model"].asText()).isEqualTo("deepseek/deepseek-v4.1-flash-eco")
        assertThat(body["stream"].asBoolean()).isTrue()
        assertThat(body["stream_options"]["include_usage"].asBoolean()).isTrue()
        assertThat(body["reasoning_effort"].asText()).isEqualTo("high")
        assertThat(body["max_completion_tokens"].asInt()).isEqualTo(1000)
        assertThat(body["tools"][0]["function"]["name"].asText()).isEqualTo("search_jobs")
        assertThat(body["tool_choice"].asText()).isEqualTo("auto")
        assertThat(body["user"].asText()).isEqualTo("u_abc")
        assertThat(headers.single()["authorization"]).isEqualTo("Bearer test-key")
        assertThat(headers.single()["x-opengateway-user-id"]).isEqualTo("u_abc")
    }

    @Test
    fun `조각난 도구 호출을 index 로 모은다`() {
        responders += {
            it.stream(
                delta("""{"reasoning_content":"검색하자"}"""),
                delta("""{"tool_calls":[{"index":0,"id":"call_a","type":"function","function":{"name":"search_jobs","arguments":""}}]}"""),
                delta("""{"tool_calls":[{"index":0,"function":{"arguments":"{\"keyword\":"}}]}"""),
                delta("""{"tool_calls":[{"index":1,"id":"call_b","type":"function","function":{"name":"get_job","arguments":"{\"id\":7}"}}]}"""),
                delta("""{"tool_calls":[{"index":0,"function":{"arguments":"\"간호\"}"}}]}""", finish = "tool_calls"),
                usage,
                "[DONE]",
            )
        }

        val arguments = StringBuilder()
        val listener = object : ChatStreamListener {
            override fun onToolArgumentsDelta(text: String) { arguments.append(text) }
        }

        val completion = client().complete(request(tools = true), listener)

        assertThat(completion.finishReason).isEqualTo(FinishReason.TOOL_CALLS)
        assertThat(arguments).hasSize(completion.message.toolCalls.sumOf { it.arguments.length })
        assertThat(completion.message.toolCalls).containsExactly(
            ToolCall("call_a", "search_jobs", """{"keyword":"간호"}"""),
            ToolCall("call_b", "get_job", """{"id":7}"""),
        )
        assertThat(completion.message.reasoningContent).isEqualTo("검색하자")
    }

    @Test
    fun `생각을 담은 도구 호출 메시지는 저장 형식 그대로 다시 보낼 수 있다`() {
        val message = ChatMessage(
            role = ChatRole.ASSISTANT,
            reasoningContent = "검색하자",
            toolCalls = listOf(ToolCall("call_a", "search_jobs", """{"keyword":"간호"}""")),
        )
        val json = message.toJson(mapper)

        assertThat(json["content"].isNull).isTrue()
        assertThat(json["reasoning_content"].asText()).isEqualTo("검색하자")
        assertThat(json["tool_calls"][0]["function"]["arguments"].asText()).isEqualTo("""{"keyword":"간호"}""")
        assertThat(ChatMessage.fromJson(mapper.readTree(mapper.writeValueAsString(json)))).isEqualTo(message)
    }

    @Test
    fun `출력 전 429 는 Retry-After 만큼 기다렸다가 다시 보낸다`() {
        responders += { it.respond(429, """{"error":{"message":"slow down","type":"rate_limit_error","code":"concurrency_limit_exceeded"}}""", mapOf("Retry-After" to "0")) }
        responders += { it.stream(delta("""{"content":"됐다"}""", finish = "stop"), usage, "[DONE]") }
        var retried = 0
        val listener = object : ChatStreamListener {
            override fun onRetry(attempt: Int) { retried = attempt }
        }

        val completion = client().complete(request(), listener)

        assertThat(completion.message.content).isEqualTo("됐다")
        assertThat(completion.attempts).isEqualTo(2)
        assertThat(retried).isEqualTo(2)
        assertThat(requests).hasSize(2)
    }

    @Test
    fun `잔액 부족과 예산 초과는 다시 보내지 않고 공급자를 막는 오류로 알린다`() {
        responders += { it.respond(402, """{"error":{"message":"Insufficient balance","type":"insufficient_quota","code":"insufficient_balance"}}""") }
        assertThatThrownBy { client().complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) {
                assertThat(it.kind).isEqualTo(LlmErrorKind.INSUFFICIENT_BALANCE)
                assertThat(it.kind.blocksProvider).isTrue()
            }

        responders += { it.respond(429, """{"error":{"message":"Budget exceeded","type":"budget_exceeded","code":"budget_exceeded"}}""") }
        assertThatThrownBy { client().complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) { assertThat(it.kind).isEqualTo(LlmErrorKind.BUDGET_EXCEEDED) }

        assertThat(requests).hasSize(2)
    }

    @Test
    fun `컨텍스트 초과는 따로 구분한다`() {
        responders += {
            it.respond(400, """{"error":{"message":"This model's maximum context length is 1000000 tokens","type":"invalid_request_error","code":"invalid_request"}}""")
        }
        assertThatThrownBy { client().complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) { assertThat(it.kind).isEqualTo(LlmErrorKind.CONTEXT_TOO_LONG) }
    }

    @Test
    fun `끝을 알리지 않고 끊긴 스트림은 출력 전이면 다시 보내고 계속 끊기면 실패한다`() {
        repeat(3) { responders += { it.stream(delta("""{"reasoning_content":"생각"}""")) } }

        assertThatThrownBy { client(maxRetries = 2).complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) {
                assertThat(it.kind).isEqualTo(LlmErrorKind.INCOMPLETE)
                assertThat(it.afterVisibleOutput).isFalse()
            }
        assertThat(requests).hasSize(3)
    }

    @Test
    fun `글이 나간 뒤 끊기면 다시 보내지 않는다`() {
        responders += { it.stream(delta("""{"content":"반쯤"}""")) }

        assertThatThrownBy { client().complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) {
                assertThat(it.kind).isEqualTo(LlmErrorKind.INCOMPLETE)
                assertThat(it.afterVisibleOutput).isTrue()
            }
        assertThat(requests).hasSize(1)
    }

    @Test
    fun `스트림 중간의 오류 조각을 분류한다`() {
        responders += {
            it.stream(
                delta("""{"content":"시작"}"""),
                """{"error":{"message":"upstream overloaded","type":"overloaded","code":529}}""",
            )
        }
        assertThatThrownBy { client().complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) {
                assertThat(it.kind).isEqualTo(LlmErrorKind.OVERLOADED)
                assertThat(it.afterVisibleOutput).isTrue()
            }
    }

    @Test
    fun `스트림이 멈추면 유휴 시간 뒤 끊는다`() {
        responders += {
            it.stream(delta("""{"reasoning_content":"생각"}"""))
            Thread.sleep(5_000)
        }
        val started = System.nanoTime()

        assertThatThrownBy { client(idleTimeout = Duration.ofSeconds(1), maxRetries = 0).complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) { assertThat(it.kind).isEqualTo(LlmErrorKind.TIMEOUT) }
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4))
    }

    @Test
    fun `사용자가 멈추면 진행 중인 스트림을 끊는다`() {
        val cancelled = AtomicBoolean(false)
        responders += {
            it.stream(delta("""{"content":"쓰는 중"}"""))
            Thread.sleep(5_000)
        }
        val listener = object : ChatStreamListener {
            override fun onContentDelta(text: String) { cancelled.set(true) }
        }
        val started = System.nanoTime()

        assertThatThrownBy { client().complete(request(), listener) { cancelled.get() } }
            .isInstanceOfSatisfying(LlmException::class.java) { assertThat(it.kind).isEqualTo(LlmErrorKind.CANCELLED) }
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3))
    }

    @Test
    fun `빈 줄 없이 이어 붙는 data 줄도 읽는다`() {
        responders += {
            it.responseHeaders.add("Content-Type", "text/event-stream")
            it.sendResponseHeaders(200, 0)
            val body = "data: ${delta("""{"content":"가"}""")}\ndata: ${delta("""{"content":"나"}""", finish = "stop")}\ndata: [DONE]\n"
            it.responseBody.write(body.toByteArray(StandardCharsets.UTF_8))
        }

        assertThat(client().complete(request()).message.content).isEqualTo("가나")
    }

    @Test
    fun `키가 없으면 부르지 않는다`() {
        val unconfigured = client(apiKey = "")
        assertThat(unconfigured.isConfigured).isFalse()
        assertThatThrownBy { unconfigured.complete(request()) }
            .isInstanceOfSatisfying(LlmException::class.java) { assertThat(it.kind).isEqualTo(LlmErrorKind.AUTH) }
        assertThat(requests).isEmpty()
    }
}
