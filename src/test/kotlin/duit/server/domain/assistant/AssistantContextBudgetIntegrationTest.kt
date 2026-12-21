package duit.server.domain.assistant

import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.repository.AssistantThreadRepository
import duit.server.domain.assistant.runtime.AssistantCompactor
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.support.RecordingSubscriber
import duit.server.domain.assistant.support.ScriptedLlmClient
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.json
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.text
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.tool
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.llm.ToolChoice
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * 공급자는 256K 를 넘는 요청에 비싼 요금을 매긴다. 대화가 길어지고 도구 결과가 커져도 요청(프롬프트 + 최대 출력)이 창을 넘지 않는지,
 * 압축 요청 자체도 창 안에 드는지 본다. 창을 40K 로 줄여 같은 규칙을 빠르게 돌린다.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(
    properties = [
        "assistant.enabled=true",
        "assistant.context.window-tokens=$WINDOW",
        "assistant.context.safety-margin-tokens=2000",
        "assistant.context.compact-trigger-tokens=20000",
        "assistant.context.retain-recent-tokens=6000",
        "assistant.context.summary-max-tokens=600",
        "assistant.context.compaction-chunk-tokens=8000",
        "assistant.context.max-tool-result-tokens=1500",
        "assistant.llm.max-completion-tokens=$MAX_COMPLETION",
        "assistant.llm.maintenance-max-completion-tokens=$MAINTENANCE_COMPLETION",
        "assistant.limits.daily-messages-per-user=500",
        "assistant.limits.new-user-daily-messages=500",
        "assistant.limits.daily-cost-per-user-usd=100",
        "assistant.limits.global-daily-cost-usd=100",
        "assistant.limits.global-monthly-cost-usd=1000",
    ]
)
@Import(ScriptedLlmConfig::class)
// 이 클래스만 쓰는 설정이라 끝나면 컨텍스트를 닫아 메모리를 돌려준다
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@DisplayName("AI 비서 컨텍스트 창")
class AssistantContextBudgetIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var llm: ScriptedLlmClient

    @Autowired
    private lateinit var turnService: AssistantTurnService

    @Autowired
    private lateinit var usageService: AssistantUsageService

    @Autowired
    private lateinit var compactor: AssistantCompactor

    @Autowired
    private lateinit var threadRepository: AssistantThreadRepository

    @Autowired
    private lateinit var clock: AssistantClock

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private var userId: Long = 0

    @BeforeEach
    fun setUp() {
        llm.reset()
        usageService.updateControl(paused = false, pauseMessage = null, clearProviderBlock = true, updatedBy = "test")
        userId = transactionTemplate.execute {
            TestFixtures.user(email = "budget@assistant.test", nickname = "budget", providerId = "assistant-budget-${System.nanoTime()}")
                .also(entityManager::persist).id!!
        }!!
    }

    @AfterEach
    fun tearDown() {
        // 뒤에서 도는 압축이 끝나기를 기다린 뒤 지운다
        compactor.compactNow(userId, clock.today(), 0, 0)
        transactionTemplate.executeWithoutResult { entityManager.find(User::class.java, userId)?.let(entityManager::remove) }
        llm.reset()
    }

    @Test
    fun `긴 대화가 쌓여도 모든 요청이 창 안에 들고, 대화는 요약으로 접힌다`() {
        val question = "가".repeat(1_800)
        val answer = "나".repeat(3_000)
        repeat(14) { i ->
            llm.then(text("$i 번째 답 $answer"))
            val done = ask("$i 번째 질문 $question").await().terminal()
            assertEquals("COMPLETED", done.data.path("status").asText(), "차례 $i")
        }

        assertWithinWindow()
        // 접지 않았다면 14차례 × 약 4.8K 토큰으로 창을 한참 넘었을 것이다
        assertTrue(llm.turnRequests().maxOf { llm.promptTokens(it) } > 20_000, "압축 기준을 넘을 만큼 대화가 쌓이지 않았다")
        assertTrue(llm.compactionRequests().isNotEmpty(), "압축이 한 번도 돌지 않았다")
        val thread = transactionTemplate.execute { threadRepository.findByUserId(userId) }!!
        assertTrue((thread.summaryThroughTurnId ?: 0) > 0)
        assertTrue(thread.compactionCount > 0)
    }

    @Test
    fun `한 차례 안에서 큰 도구 결과가 이어져도 창을 넘지 않고 답을 마친다`() {
        // 먼저 대화를 조금 쌓아 둔다
        repeat(3) { i ->
            llm.then(text("답 $i " + "라".repeat(2_500)))
            ask("질문 $i " + "마".repeat(1_500)).await()
        }
        repeat(7) {
            llm.then(tool("run_script", """{"purpose":"큰 결과","code":"return '다'.repeat(20000);"}"""))
        }
        llm.then(text("큰 결과를 정리했어요."))

        val done = ask("큰 결과를 여러 번 만들어 줘").await().terminal()

        assertEquals("COMPLETED", done.data.path("status").asText())
        assertWithinWindow()
        // 마지막 호출은 도구 없이 답만 받는다
        assertEquals(ToolChoice.NONE, llm.turnRequests().last().toolChoice)
    }

    @Test
    fun `압축 요약이 길게 와도 잘라서 저장해 다음 요청이 창 안에 든다`() {
        repeat(4) { i ->
            llm.then(text("답 $i " + "바".repeat(3_000)))
            ask("질문 $i " + "사".repeat(1_800)).await()
        }
        // 모델이 요약 상한(600)을 크게 넘는 요약을 돌려준다
        repeat(10) { llm.thenCompaction(json("""{"summary":"${"- " + "아".repeat(5_000)}"}""")) }
        repeat(6) { i ->
            llm.then(text("답 ${i + 4} " + "바".repeat(3_000)))
            ask("질문 ${i + 4} " + "사".repeat(1_800)).await()
        }

        assertWithinWindow()
        val thread = transactionTemplate.execute { threadRepository.findByUserId(userId) }!!
        assertTrue((thread.summaryTokens) <= 600 * 2, "요약이 상한을 크게 넘었다: ${thread.summaryTokens}")
    }

    private fun assertWithinWindow() {
        llm.turnRequests().forEachIndexed { index, request ->
            val tokens = llm.promptTokens(request)
            assertTrue(tokens + MAX_COMPLETION <= WINDOW, "차례 요청 #$index 이 창을 넘었다: 프롬프트 $tokens + 출력 $MAX_COMPLETION > $WINDOW")
        }
        llm.compactionRequests().forEachIndexed { index, request ->
            val tokens = llm.promptTokens(request)
            assertTrue(tokens + MAINTENANCE_COMPLETION <= WINDOW, "압축 요청 #$index 이 창을 넘었다: $tokens")
            assertTrue(request.maxCompletionTokens == MAINTENANCE_COMPLETION)
        }
    }

    private fun ask(text: String): RecordingSubscriber {
        val channel = turnService.start(
            AssistantUserScope.ofVerifiedOwner(userId),
            AssistantMessageRequest("m-${System.nanoTime()}", text, null, null),
        )
        return RecordingSubscriber().also { channel.subscribe(it) }
    }
}

private const val WINDOW = 40_000
private const val MAX_COMPLETION = 4_000
private const val MAINTENANCE_COMPLETION = 2_000
