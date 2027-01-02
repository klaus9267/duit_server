package duit.server.domain.assistant

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.LiveConnection
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.support.RecordingSubscriber
import duit.server.domain.assistant.support.ScriptedLlmClient
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.streamUntilCancelled
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.text
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import jakarta.servlet.AsyncEvent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockAsyncContext
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 대화 화면을 연 기기들이 같은 사용자의 새 질문을 바로 받는지 본다 (`GET api/v1/assistant/events`). 모델만 [ScriptedLlmClient] 로 바꾼다.
 * 차례는 실행 풀에서 따로 도니 테스트 트랜잭션 없이(커밋된 데이터로) 돌린다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = ["assistant.enabled=true"])
@Import(ScriptedLlmConfig::class)
@ExtendWith(OutputCaptureExtension::class)
@DisplayName("AI 비서 실시간 알림 통합")
class AssistantLiveEventsIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var llm: ScriptedLlmClient

    @Autowired
    private lateinit var turnService: AssistantTurnService

    @Autowired
    private lateinit var usageService: AssistantUsageService

    @Autowired
    private lateinit var liveHub: AssistantLiveHub

    @Autowired
    private lateinit var properties: AssistantProperties

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private val userIds = mutableListOf<Long>()
    private val connections = mutableListOf<Pair<Long, LiveConnection>>()

    @BeforeEach
    fun setUp() {
        llm.reset()
        usageService.updateControl(paused = false, pauseMessage = null, clearProviderBlock = true, updatedBy = "test")
    }

    @AfterEach
    fun tearDown() {
        connections.forEach { (userId, connection) -> liveHub.disconnect(userId, connection) }
        connections.clear()
        userIds.forEach { id -> transactionTemplate.executeWithoutResult { entityManager.find(User::class.java, id)?.let(entityManager::remove) } }
        userIds.clear()
        llm.reset()
    }

    @Test
    fun `새 질문은 대화 화면을 연 다른 기기에 바로 알리고, hello 는 답하는 중인 차례를 알려 준다`() {
        val userId = newUser("ask")
        val otherDevice = listen(userId)
        val stranger = listen(newUser("stranger"))
        // 출력 검사가 48자 늦춰 흘리니 그보다 길게
        llm.then(streamUntilCancelled("간호사 국가시험은 해마다 1월에 치르고, 원서 접수는 가을에 시작해요. 시험 장소와 시간은 국시원이 알려 줘요."))

        val channel = turnService.start(
            AssistantUserScope.ofVerifiedOwner(userId),
            AssistantMessageRequest("m-live-1", "국시 일정 알려줘", screen = "JOBS"),
        )
        val events = RecordingSubscriber().also { channel.subscribe(it) }

        val announced = otherDevice.named("turn").single()
        assertEquals(channel.turnId, announced.path("turnId").asLong())
        assertEquals("m-live-1", announced.path("clientMessageId").asText())
        assertEquals("국시 일정 알려줘", announced.path("userText").asText())
        assertEquals("JOBS", announced.path("screen").asText())
        assertEquals("RUNNING", announced.path("status").asText())
        assertTrue(announced.path("createdAt").asText().isNotBlank(), announced.toString())
        assertTrue(stranger.events.isEmpty(), "다른 사용자에게는 알리지 않는다")

        // 늦게 붙은 기기는 hello 로 답하는 중인 차례를 알고 따라 붙는다
        val running = turnService.liveHello(userId)
        assertEquals(channel.turnId, running.path("latestTurnId").asLong())
        assertEquals(channel.turnId, running.path("runningTurnId").asLong())
        assertEquals(properties.run.heartbeatInterval.seconds, running.path("heartbeatSeconds").asLong())

        waitUntil { channel.openText().isNotEmpty() }
        assertTrue(turnService.cancel(userId, channel.turnId).cancelled)
        assertEquals("CANCELLED", events.await().terminal().data.path("status").asText())
        val idle = turnService.liveHello(userId)
        assertEquals(channel.turnId, idle.path("latestTurnId").asLong())
        assertTrue(idle.path("runningTurnId").isNull, idle.toString())
        assertTrue(turnService.liveHello(newUser("empty")).path("latestTurnId").isNull)
    }

    @Test
    fun `실시간 알림은 hello 를 먼저 보내고, 이어서 이 사용자의 알림을 흘린다`() {
        val userId = newUser("live")
        llm.then(text("반가워요."))
        val turnId = ask(userId, "안녕")

        val result = mockMvc.perform(get("/api/v1/assistant/events").header(HttpHeaders.AUTHORIZATION, authHeader(userId)))
            .andExpect(request().asyncStarted())
            .andReturn()
        assertEquals("no", result.response.getHeader("X-Accel-Buffering"))
        assertEquals(1, liveHub.connectionCount(userId))

        liveHub.publish(userId, "turn", objectMapper.createObjectNode().put("turnId", 99))
        liveHub.publish(userId + 1_000_000, "turn", objectMapper.createObjectNode().put("turnId", 100))

        val body = result.response.getContentAsString(StandardCharsets.UTF_8)
        assertTrue(body.startsWith("event:hello"), body)
        assertTrue(body.contains("\"latestTurnId\":$turnId"), body)
        assertTrue(body.contains("\"runningTurnId\":null"), body)
        assertTrue(body.contains("event:turn\ndata:{\"turnId\":99}"), body)
        assertFalse(body.contains("\"turnId\":100"), "다른 사용자의 알림은 오지 않는다: $body")
        mockMvc.perform(get("/api/v1/assistant/events")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `정해 둔 시간이 지나 닫은 연결은 서버 오류가 아니다`(output: CapturedOutput) {
        val userId = newUser("long")
        val result = mockMvc.perform(get("/api/v1/assistant/events").header(HttpHeaders.AUTHORIZATION, authHeader(userId)))
            .andExpect(request().asyncStarted())
            .andReturn()

        val connection = result.request.asyncContext as MockAsyncContext
        connection.listeners.forEach { it.onTimeout(AsyncEvent(connection)) }
        val body = mockMvc.perform(asyncDispatch(result)).andReturn().response.getContentAsString(StandardCharsets.UTF_8)

        assertEquals(0, liveHub.connectionCount(userId))
        assertFalse(body.contains("INTERNAL_SERVER_ERROR"), body)
        assertFalse(output.all.contains("Server error"), "운영 알림이 간다")
    }

    @Test
    fun `연결이 너무 많으면 가장 오래된 것을 닫고, 끊긴 연결은 뗀다`() {
        val userId = newUser("many")
        val limit = properties.run.maxLiveConnectionsPerUser
        val devices = (0..limit).map { listen(userId) }

        assertEquals(limit, liveHub.connectionCount(userId))
        assertTrue(devices.first().completed, "가장 오래된 연결은 닫힌다")
        assertFalse(devices.last().completed)

        devices.last().alive = false
        liveHub.publish(userId, "turn", objectMapper.createObjectNode().put("turnId", 1))
        assertEquals(limit - 1, liveHub.connectionCount(userId))
        assertTrue(devices.first().events.isEmpty(), "닫힌 연결에는 보내지 않는다")
        assertEquals(1, devices[1].named("turn").size)
    }

    private fun newUser(name: String): Long = transactionTemplate.execute {
        TestFixtures.user(nickname = name, providerId = "live-events-$name-${System.nanoTime()}")
            .also(entityManager::persist).id!!
    }!!.also(userIds::add)

    /** 질문하고 답이 끝날 때까지 기다린다 */
    private fun ask(userId: Long, text: String): Long {
        val events = RecordingSubscriber().also {
            turnService.start(AssistantUserScope.ofVerifiedOwner(userId), AssistantMessageRequest("m-${System.nanoTime()}", text)).subscribe(it)
        }.await()
        return events.terminal().data.path("turnId").asLong()
    }

    private fun waitUntil(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "조건을 기다리다 시간이 지났다" }
            Thread.sleep(20)
        }
    }

    private fun listen(userId: Long): RecordingLive = RecordingLive().also {
        liveHub.connect(userId, it)
        connections += userId to it
    }

    private class RecordingLive : LiveConnection {
        override val device = null
        val events = CopyOnWriteArrayList<Pair<String, JsonNode>>()

        @Volatile
        var alive = true

        @Volatile
        var completed = false

        override fun send(name: String, data: JsonNode): Boolean {
            if (alive) events += name to data
            return alive
        }

        override fun heartbeat() = alive

        override fun complete() {
            completed = true
        }

        fun named(name: String): List<JsonNode> = events.filter { it.first == name }.map { it.second }
    }
}
