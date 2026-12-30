package duit.server.domain.assistant

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.entity.AssistantTurn
import duit.server.domain.assistant.repository.AssistantTurnRepository
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.LiveConnection
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.support.RecordingSubscriber
import duit.server.domain.assistant.support.ScriptedLlmClient
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.fail
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.text
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.tool
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.llm.ChatRole
import duit.server.infrastructure.external.llm.LlmErrorKind
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 위젯에 넣은 값이 저장되고, 다른 기기에 알려지고, 다음 질문에서 비서에게 한 번 알려지는지 본다. 모델만 [ScriptedLlmClient] 로 바꾼다.
 * 차례는 실행 풀에서 따로 도니 테스트 트랜잭션 없이(커밋된 데이터로) 돌린다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = ["assistant.enabled=true"])
@Import(ScriptedLlmConfig::class)
@DisplayName("AI 비서 위젯 입력 통합")
class AssistantWidgetInputIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var llm: ScriptedLlmClient

    @Autowired
    private lateinit var turnService: AssistantTurnService

    @Autowired
    private lateinit var usageService: AssistantUsageService

    @Autowired
    private lateinit var turnRepository: AssistantTurnRepository

    @Autowired
    private lateinit var liveHub: AssistantLiveHub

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
    fun `퀴즈에서 고른 답은 저장되어 기록과 다른 기기에 가고, 다음 질문 앞에 한 번만 붙는다`() {
        val userId = newUser("quiz")
        val otherDevice = listen(userId)
        llm.then(tool("render_widget", QUIZ)).then(text("다 풀면 틀린 문제를 같이 봐요."))
        val quizTurn = ask(userId, "국시 퀴즈 내줘")
        val widgetId = widgetIdOf(quizTurn)

        // 다른 기기도 새 질문을 바로 안다
        val announced = otherDevice.named("turn").single()
        assertEquals(quizTurn.id, announced.path("turnId").asLong())
        assertEquals("국시 퀴즈 내줘", announced.path("userText").asText())
        assertEquals("RUNNING", announced.path("status").asText())

        saveInputs(userId, quizTurn.id!!, widgetId, """{"quizzes":{"root":{"answers":{"q1":"X","q2":1},"index":1,"finished":true}}}""", "d-phone")
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.turnId").value(quizTurn.id!!))
            .andExpect(jsonPath("$.widgetId").value(widgetId))
            .andExpect(jsonPath("$.revision").value(1))

        val pushed = otherDevice.named("widget_inputs").single()
        assertEquals(widgetId, pushed.path("widgetId").asText())
        assertEquals(1, pushed.path("revision").asInt())
        assertEquals("d-phone", pushed.path("deviceId").asText())
        assertEquals("X", pushed.path("inputs").path("quizzes").path("root").path("answers").path("q1").asText())

        mockMvc.perform(get("/api/v1/assistant/messages").header(HttpHeaders.AUTHORIZATION, authHeader(userId)))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].widgetInputs.$widgetId.revision").value(1))
            .andExpect(jsonPath("$.items[0].widgetInputs.$widgetId.inputs.quizzes.root.answers.q1").value("X"))
            .andExpect(jsonPath("$.items[0].widgetInputs.$widgetId.inputs.quizzes.root.finished").value(true))

        // 다음 질문: 비서가 고른 답을 본다
        llm.then(text("1번은 손 위생 시점을 다시 볼게요."))
        val reviewTurn = ask(userId, "내가 틀린거 해석좀")
        val reviewMessage = llm.turnRequests().last().messages.last()
        assertEquals(ChatRole.USER, reviewMessage.role)
        val note = reviewMessage.content!!
        assertTrue(note.contains("[위젯 입력"), note)
        assertTrue(note.contains("「간호 기초 퀴즈」 위젯 (질문 \"국시 퀴즈 내줘\"의 답)"), note)
        assertTrue(note.contains("2문제 중 2문제 풂, 1문제 맞힘 (다 풂)"), note)
        assertTrue(note.contains("틀림 1번 「손 위생은 환자와 접촉하기 전에 한다」 고른 답: X, 정답: O"), note)
        assertTrue(note.trimEnd().endsWith("\n\n내가 틀린거 해석좀"), note)
        assertTrue(savedTurn(userId, reviewTurn.id!!).widgetNote!!.contains("틀림 1번"))

        // 그다음 질문: 지난 질문은 붙였던 그대로 다시 들어가고(캐시), 이미 알린 값은 다시 붙지 않는다
        llm.then(text("좋아요."))
        ask(userId, "고마워")
        val third = llm.turnRequests().last().messages
        assertEquals(note, third.single { it.role == ChatRole.USER && it.content!!.endsWith("내가 틀린거 해석좀") }.content)
        assertFalse(third.last().content!!.contains("[위젯 입력"), third.last().content)
    }

    @Test
    fun `답을 다시 고치면 revision 이 오르고 다음 질문에 다시 붙으며, 같은 값은 알리지 않는다`() {
        val userId = newUser("revise")
        llm.then(tool("render_widget", QUIZ)).then(text("풀어 보세요."))
        val quizTurn = ask(userId, "퀴즈")
        val widgetId = widgetIdOf(quizTurn)
        val device = listen(userId)
        val first = """{"quizzes":{"root":{"answers":{"q1":"X"},"index":0}}}"""

        saveInputs(userId, quizTurn.id!!, widgetId, first, "d-a").andExpect(jsonPath("$.revision").value(1))
        saveInputs(userId, quizTurn.id!!, widgetId, first, "d-b").andExpect(jsonPath("$.revision").value(1))
        assertEquals(1, device.named("widget_inputs").size, "같은 값은 다른 기기에 다시 알리지 않는다")

        llm.then(text("확인했어요."))
        ask(userId, "어때?")
        assertTrue(llm.turnRequests().last().messages.last().content!!.contains("틀림 1번"))

        saveInputs(userId, quizTurn.id!!, widgetId, """{"quizzes":{"root":{"answers":{"q1":"X","q2":2},"index":1,"finished":true}}}""", "d-b")
            .andExpect(jsonPath("$.revision").value(2))
        assertEquals(listOf(1, 2), device.named("widget_inputs").map { it.path("revision").asInt() })

        llm.then(text("2번도 볼게요."))
        ask(userId, "이번엔?")
        val note = llm.turnRequests().last().messages.last().content!!
        assertTrue(note.contains("2문제 중 2문제 풂, 0문제 맞힘 (다 풂)"), note)
        assertTrue(note.contains("틀림 2번"), note)
    }

    @Test
    fun `실패한 차례에 붙였던 값은 다음 질문에 다시 붙는다`() {
        val userId = newUser("retry")
        llm.then(tool("render_widget", QUIZ)).then(text("풀어 보세요."))
        val quizTurn = ask(userId, "퀴즈")
        saveInputs(userId, quizTurn.id!!, widgetIdOf(quizTurn), """{"quizzes":{"root":{"answers":{"q1":"X"}}}}""", null)
            .andExpect(status().isOk)

        llm.then(fail(LlmErrorKind.TIMEOUT, "timeout"))
        val failed = ask(userId, "해설해 줘")
        assertTrue(savedTurn(userId, failed.id!!).widgetNote!!.contains("틀림 1번"))

        llm.then(text("1번 해설이에요."))
        ask(userId, "해설해 줘")
        val note = llm.turnRequests().last().messages.last().content!!
        assertTrue(note.contains("틀림 1번"), note)
    }

    @Test
    fun `남의 차례, 없는 위젯, 틀린 값은 받지 않는다`() {
        val alice = newUser("alice")
        val bob = newUser("bob")
        llm.then(tool("render_widget", QUIZ)).then(text("풀어 보세요."))
        val turn = ask(alice, "퀴즈")
        val widgetId = widgetIdOf(turn)
        val valid = """{"quizzes":{"root":{"answers":{"q1":"O"}}}}"""

        saveInputs(bob, turn.id!!, widgetId, valid, null).andExpect(status().isNotFound)
        saveInputs(alice, turn.id!!, "w_nothere", valid, null).andExpect(status().isNotFound)
        saveInputs(alice, turn.id!!, "w bad", valid, null).andExpect(status().isBadRequest)
        saveInputs(alice, turn.id!!, widgetId, """{"state":{"a":{"b":1}}}""", null).andExpect(status().isBadRequest)
        saveInputs(alice, turn.id!!, widgetId, valid, "기기 1").andExpect(status().isBadRequest)
        val big = (1..40).joinToString(",") { """"k$it":"${"가".repeat(1_000)}"""" }
        saveInputs(alice, turn.id!!, widgetId, """{"state":{$big}}""", null).andExpect(status().isBadRequest)

        // 남이 저장에 실패한 위젯은 그대로 비어 있다
        mockMvc.perform(get("/api/v1/assistant/messages").header(HttpHeaders.AUTHORIZATION, authHeader(alice)))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items[0].widgetInputs").isEmpty)
        mockMvc.perform(
            put("/api/v1/assistant/turns/${turn.id}/widgets/$widgetId/inputs")
                .contentType(MediaType.APPLICATION_JSON).content("""{"inputs":$valid}""")
        ).andExpect(status().isUnauthorized)
    }

    private fun newUser(name: String): Long = transactionTemplate.execute {
        TestFixtures.user(nickname = name, providerId = "widget-input-$name-${System.nanoTime()}")
            .also(entityManager::persist).id!!
    }!!.also(userIds::add)

    /** 질문하고 답이 끝날 때까지 기다린다 */
    private fun ask(userId: Long, text: String): AssistantTurn {
        val events = RecordingSubscriber().also {
            turnService.start(AssistantUserScope.ofVerifiedOwner(userId), AssistantMessageRequest("m-${System.nanoTime()}", text)).subscribe(it)
        }.await()
        return savedTurn(userId, events.terminal().data.path("turnId").asLong())
    }

    private fun savedTurn(userId: Long, turnId: Long): AssistantTurn = transactionTemplate.execute { turnRepository.findOwned(userId, turnId) }!!

    private fun widgetIdOf(turn: AssistantTurn): String =
        objectMapper.readTree(turn.partsJson).single { it.path("type").asText() == "widget" }.path("widget").path("id").asText()

    private fun saveInputs(userId: Long, turnId: Long, widgetId: String, inputs: String, deviceId: String?): ResultActions =
        mockMvc.perform(
            put("/api/v1/assistant/turns/$turnId/widgets/$widgetId/inputs").header(HttpHeaders.AUTHORIZATION, authHeader(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().apply {
                    set<JsonNode>("inputs", objectMapper.readTree(inputs))
                    deviceId?.let { put("deviceId", it) }
                }.toString())
        )

    private fun listen(userId: Long): RecordingLive = RecordingLive().also {
        liveHub.connect(userId, it)
        connections += userId to it
    }

    private class RecordingLive : LiveConnection {
        override val device = null
        val events = CopyOnWriteArrayList<Pair<String, JsonNode>>()

        override fun send(name: String, data: JsonNode): Boolean {
            events += name to data
            return true
        }

        override fun heartbeat() = true

        override fun complete() = Unit

        fun named(name: String): List<JsonNode> = events.filter { it.first == name }.map { it.second }
    }

    companion object {
        private val QUIZ = """{"widget":{"title":"간호 기초 퀴즈","root":{"type":"quiz","questions":[
            {"id":"q1","prompt":"손 위생은 환자와 접촉하기 전에 한다","choices":[{"label":"O","value":"O"},{"label":"X","value":"X"}],"answer":"O","explanation":"접촉 전·후 모두 한다"},
            {"id":"q2","prompt":"정상 성인의 호흡수는?","choices":[{"label":"12~20회","value":1},{"label":"30~40회","value":2}],"answer":1}
        ]}}}"""
    }
}
