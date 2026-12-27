package duit.server.domain.assistant

import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.dto.AssistantWidgetInputsRequest
import duit.server.domain.assistant.entity.AssistantMemoryCategory
import duit.server.domain.assistant.entity.AssistantMemorySource
import duit.server.domain.assistant.entity.AssistantThread
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.assistant.runtime.AssistantCompactor
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.AssistantConversationEraser
import duit.server.domain.assistant.service.AssistantDutyAccess
import duit.server.domain.assistant.service.AssistantMemoryService
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.service.AssistantWidgetInputService
import duit.server.domain.assistant.support.RecordingSubscriber
import duit.server.domain.assistant.support.ScriptedLlmClient
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.json
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.streamUntilCancelled
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.text
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.tool
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.support.CommittedIntegrationTestSupport
import jakarta.persistence.EntityNotFoundException
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@TestPropertySource(properties = ["assistant.enabled=true"])
@Import(ScriptedLlmConfig::class)
@DisplayName("AI 비서 대화 지우기")
class AssistantConversationEraserTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var llm: ScriptedLlmClient

    @Autowired
    private lateinit var eraser: AssistantConversationEraser

    @Autowired
    private lateinit var turnService: AssistantTurnService

    @Autowired
    private lateinit var usageService: AssistantUsageService

    @Autowired
    private lateinit var memoryService: AssistantMemoryService

    @Autowired
    private lateinit var widgetInputService: AssistantWidgetInputService

    @Autowired
    private lateinit var dutyAccess: AssistantDutyAccess

    @Autowired
    private lateinit var compactor: AssistantCompactor

    @Autowired
    private lateinit var threadRepository: AssistantThreadRepository

    @Autowired
    private lateinit var clock: AssistantClock

    @BeforeEach
    fun setUp() {
        llm.reset()
        usageService.updateControl(paused = false, pauseMessage = null, clearProviderBlock = true, updatedBy = "test")
    }

    @AfterEach
    fun tearDown() = llm.reset()

    @Test
    fun `나눈 대화만 지우고, 기억과 오늘 횟수, 설정은 남긴다`() {
        val userId = createUser()
        val other = createUser()
        val turnId = askWithWidget(userId)
        ask(userId, "안녕")
        compactor.compactNow(userId, clock.today(), 0, 1)
        memoryService.save(userId, AssistantMemoryCategory.GOAL, "국시 합격", AssistantMemorySource.USER)
        dutyAccess.change(userId, allowed = true)
        askWithWidget(other)
        assertThat(rowsOf(userId)).isEqualTo(mapOf("assistant_turns" to 2L, "assistant_actions" to 1L, "assistant_widget_inputs" to 1L))

        call(HttpMethod.DELETE, "/api/v1/assistant/messages", userId).andExpect(status().isNoContent)

        assertThat(rowsOf(userId).values).containsOnly(0L)
        assertThat(turnService.history(userId, null, 20).items).isEmpty()
        assertThrows<EntityNotFoundException> { turnService.attach(userId, turnId) }
        assertThat(threadOf(userId).summary).isNull()
        assertThat(memoryService.list(userId).map { it.content }).containsExactly("국시 합격")
        assertThat(usageService.quota(userId).used).isEqualTo(2)
        assertThat(dutyAccess.isAllowed(userId)).isTrue()
        assertThat(rowsOf(other)).isEqualTo(mapOf("assistant_turns" to 1L, "assistant_actions" to 1L, "assistant_widget_inputs" to 1L))

        ask(userId, "다시 안녕")
        assertThat(llm.turnRequests().last().messages.joinToString { it.content.orEmpty() }).contains("다시 안녕").doesNotContain("북마크 버튼")
        assertThat(turnService.history(userId, null, 20).items.map { it.userText }).containsExactly("다시 안녕")
    }

    @Test
    fun `답을 쓰는 중이면 지우지 않는다`() {
        val userId = createUser()
        llm.then(streamUntilCancelled("간호사 국가시험은 해마다 1월에 치르고, 원서 접수는 가을에 시작해요. 시험 장소와 시간은 국시원이 알려 줘요."))
        val channel = start(userId, "국시 일정 알려줘")
        val events = RecordingSubscriber().also { channel.subscribe(it) }

        call(HttpMethod.DELETE, "/api/v1/assistant/messages", userId)
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("ASSISTANT_BUSY"))
            .andExpect(jsonPath("$.message").value("답을 다 쓴 뒤에 지울 수 있어요"))

        turnService.cancel(userId, channel.turnId)
        events.await()
        assertThat(turnService.history(userId, null, 20).items).hasSize(1)
        eraser.clear(userId)
        assertThat(turnService.history(userId, null, 20).items).isEmpty()
    }

    @Test
    fun `돌고 있던 요약이 끝나도 지운 대화를 되돌려 놓지 않는다`() {
        val userId = createUser()
        ask(userId, "나는 간호학과 4학년이야")
        val summarizing = CountDownLatch(1)
        val erased = CountDownLatch(1)
        llm.thenCompaction { request, listener, cancellation ->
            summarizing.countDown()
            check(erased.await(10, TimeUnit.SECONDS))
            json("""{"summary":"- 간호학과 4학년","memories":[{"category":"PROFILE","content":"간호학과 4학년"}]}""").run(request, listener, cancellation)
        }
        val compaction = thread { compactor.compactNow(userId, clock.today(), 0, 0) }
        check(summarizing.await(10, TimeUnit.SECONDS))

        eraser.clear(userId)
        erased.countDown()
        compaction.join(10_000)

        assertThat(threadOf(userId).summary).isNull()
        assertThat(memoryService.list(userId)).isEmpty()
    }

    @Test
    fun `지울 대화가 없어도 된다`() {
        val userId = createUser()

        call(HttpMethod.DELETE, "/api/v1/assistant/messages", userId).andExpect(status().isNoContent)
        ask(userId, "안녕")
        repeat(2) { call(HttpMethod.DELETE, "/api/v1/assistant/messages", userId).andExpect(status().isNoContent) }

        assertThat(turnService.history(userId, null, 20).items).isEmpty()
    }

    /** 서버 버튼과 입력칸이 있는 답을 하나 받고, 입력칸에 값을 넣는다 */
    private fun askWithWidget(userId: Long): Long {
        val widget = """{"widget":{"title":"북마크 버튼","state":{"n":1},"root":{"type":"column","children":[
            {"type":"number_input","bind":"n","label":"수"},
            {"type":"button","label":"북마크","action":{"type":"subscribe","subscription":{"type":"JOB_KEYWORD","keyword":"신규"}}}]}}}"""
        llm.then(tool("render_widget", widget)).then(text("북마크 버튼이에요."))
        val turnId = ask(userId, "북마크 버튼 만들어줘")
        val part = turnService.history(userId, null, 1).items.single().parts.single { it["type"].asText() == "widget" }
        val inputs = objectMapper.readTree("""{"state":{"n":3}}""")
        widgetInputService.save(userId, turnId, part["widget"]["id"].asText(), AssistantWidgetInputsRequest(inputs))
        return turnId
    }

    private fun start(userId: Long, text: String) =
        turnService.start(AssistantUserScope.ofVerifiedOwner(userId), AssistantMessageRequest("m-${System.nanoTime()}", text, null, null))

    private fun ask(userId: Long, text: String): Long =
        RecordingSubscriber().also { start(userId, text).subscribe(it) }.await().terminal().data["turnId"].asLong()

    private fun threadOf(userId: Long): AssistantThread = transactionTemplate.execute { threadRepository.findByUserId(userId) }!!

    private fun rowsOf(userId: Long): Map<String, Long> = transactionTemplate.execute {
        listOf("assistant_turns", "assistant_actions", "assistant_widget_inputs").associateWith { table ->
            (entityManager.createNativeQuery("SELECT COUNT(*) FROM $table WHERE user_id = :userId").setParameter("userId", userId).singleResult as Number).toLong()
        }
    }!!
}
