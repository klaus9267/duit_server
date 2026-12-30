package duit.server.domain.assistant

import duit.server.application.common.ErrorCode
import duit.server.domain.assistant.dto.AssistantHistoryResponse
import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.entity.AssistantDailyBudget
import duit.server.domain.assistant.entity.AssistantDailyUsage
import duit.server.domain.assistant.entity.TurnUsage
import duit.server.domain.assistant.service.AssistantClock
import duit.server.domain.assistant.service.AssistantException
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUsageService.Availability
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.support.RecordingSubscriber
import duit.server.domain.assistant.support.ScriptedLlmClient
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.streamUntilCancelled
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.text
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.tool
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.domain.plus.service.PlusSubscriptionWriter
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Import
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDate

/** 하루에 물을 수 있는 횟수: 무료와 듀잇 플러스의 차이, 세지 않는 질문, 서비스 전체 비용 상한 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = ["assistant.enabled=true"])
@Import(ScriptedLlmConfig::class)
@DisplayName("AI 비서 하루 횟수 통합")
class AssistantQuotaIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var llm: ScriptedLlmClient

    @Autowired
    private lateinit var turnService: AssistantTurnService

    @Autowired
    private lateinit var usageService: AssistantUsageService

    @Autowired
    private lateinit var plusSubscriptionWriter: PlusSubscriptionWriter

    @Autowired
    private lateinit var clock: AssistantClock

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private val userIds = mutableListOf<Long>()

    @BeforeEach
    fun setUp() {
        llm.reset()
        forgetSnapshot()
    }

    @AfterEach
    fun tearDown() {
        userIds.forEach { id -> transactionTemplate.executeWithoutResult { entityManager.find(User::class.java, id)?.let(entityManager::remove) } }
        userIds.clear()
        llm.reset()
        forgetSnapshot()
    }

    @Nested
    @DisplayName("듀잇 플러스")
    inner class Plus {

        @Test
        fun `플러스는 하루 60번이고, 가입한 날에도 줄이지 않는다`() {
            val free = newUser("free")
            val plus = newPlusUser("plus")

            assertEquals(10, usageService.quota(free).limit, "가입한 날은 하루 10번")
            assertEquals(60, usageService.quota(plus).limit)

            use(plus, messages = 59)
            assertEquals(1, usageService.quota(plus).remaining)
            ask(plus, "마지막 질문").await()

            val error = assertThrows<AssistantException> { ask(plus, "하나 더") }
            assertEquals(ErrorCode.ASSISTANT_DAILY_LIMIT, error.errorCode)
        }

        @Test
        fun `가입한 날이 지난 무료 회원은 하루 30번이다`() {
            val userId = newUser("yesterday", joinedDaysAgo = 1)

            assertEquals(30, usageService.quota(userId).limit)
        }

        @Test
        fun `플러스가 끝나면 그날 쓴 횟수는 그대로 두고 무료 한도로 센다`() {
            val userId = newPlusUser("ended", joinedDaysAgo = 1)
            use(userId, messages = 40)

            plusSubscriptionWriter.takeBack(userId)

            val quota = usageService.quota(userId)
            assertEquals(30, quota.limit)
            assertEquals(40, quota.used)
            assertEquals(0, quota.remaining)
        }

        @Test
        fun `횟수가 남아도 하루 비용이 정한 만큼을 넘으면 그날은 멈춘다`() {
            val free = newUser("free-cost")
            val plus = newPlusUser("plus-cost")
            use(free, messages = 1, costMicros = 50_000)
            use(plus, messages = 1, costMicros = 199_999)

            assertEquals(0, usageService.quota(free).remaining)
            assertEquals(59, usageService.quota(plus).remaining, "플러스는 무료보다 많이 쓸 수 있다")

            ask(plus, "아직 된다").await()
            assertEquals(0, usageService.quota(plus).remaining)
            assertThrows<AssistantException> { ask(plus, "이제 안 된다") }
        }

        @Test
        fun `서비스 전체 비용 상한에 닿으면 무료만 닫고, 플러스는 계속 묻는다`() {
            val free = newUser("cap-free")
            val plus = newPlusUser("cap-plus")

            withTodayBudget(costMicros = 600_000) {
                val closed = usageService.availability(free) as Availability.Closed
                assertEquals(ErrorCode.ASSISTANT_UNAVAILABLE, closed.code)
                assertThrows<AssistantException> { ask(free, "안녕") }
                assertEquals(Availability.Open, usageService.availability(plus))
                assertTrue(turnService.status(plus, null).available)
                assertEquals("COMPLETED", ask(plus, "안녕").await().terminal().data.path("status").asText())
            }
        }

        @Test
        fun `점검으로 멈추면 플러스도 받지 않는다`() {
            val plus = newPlusUser("paused-plus")
            usageService.updateControl(paused = true, pauseMessage = null, clearProviderBlock = false, updatedBy = "test")

            assertEquals(ErrorCode.ASSISTANT_PAUSED, (usageService.availability(plus) as Availability.Closed).code)
        }

        @Test
        fun `플러스가 쓴 비용은 따로 적고 전체 상한에 세지 않는다`() {
            val free = newUser("count-free")
            val plus = newPlusUser("count-plus")

            withTodayBudget(costMicros = 599_000) {
                usageService.record(plus, clock.today(), TurnUsage(modelCalls = 1, costMicros = 5_000))
                assertEquals(Availability.Open, usageService.availability(free))
                forgetSnapshot()
                assertEquals(Availability.Open, usageService.availability(free), "DB 에서 다시 읽어도 같다")

                usageService.record(free, clock.today(), TurnUsage(modelCalls = 1, costMicros = 1_000))
                assertTrue(usageService.availability(free) is Availability.Closed)

                val budget = usageService.budgets(clock.today(), clock.today()).single()
                assertEquals(605_000, budget.costMicros)
                assertEquals(5_000, budget.plusCostMicros)
            }
        }
    }

    @Nested
    @DisplayName("세지 않는 질문")
    inner class Uncounted {

        @Test
        fun `답을 주지 못한 질문은 세지 않고, 그렇다고 답 아래에 남긴다`() {
            val userId = newUser("decline")
            decline("이번 달 급여는 저에게 오지 않아서 몰라요.")

            val events = ask(userId, "이번 달 월급 얼마야?").await()

            assertEquals(0, events.terminal().data.path("quota").path("used").asInt())
            assertEquals(10, events.terminal().data.path("quota").path("remaining").asInt())
            assertEquals(0, usageService.quota(userId).used)
            val parts = history(userId).items.single().parts
            assertEquals(listOf("text", "notice"), parts.map { it.path("type").asText() }, "도구를 부른 자취는 남기지 않는다")
            assertEquals("ASSISTANT_NOT_COUNTED", parts[1].path("code").asText())
            assertEquals("이 질문은 횟수에 넣지 않았어요.", parts[1].path("text").asText())

            llm.then(text("안녕하세요!"))
            ask(userId, "안녕").await()
            assertEquals(1, usageService.quota(userId).used, "다음 질문은 그대로 센다")
        }

        @Test
        fun `하루에 열 번까지만 빼 준다`() {
            val userId = newUser("decline-many")
            use(userId, messages = 3, uncounted = 9)

            decline("몰라요.")
            ask(userId, "열 번째").await()
            assertEquals(3, usageService.quota(userId).used)

            decline("몰라요.")
            ask(userId, "열한 번째").await()

            assertEquals(4, usageService.quota(userId).used)
            assertEquals(listOf("text"), history(userId).items.last().parts.map { it.path("type").asText() }, "셌으면 세지 않았다고 하지 않는다")
        }

        @Test
        fun `한 질문에서 여러 번 불러도 한 번만 뺀다`() {
            val userId = newUser("decline-twice")
            use(userId, messages = 5)
            llm.then(tool("decline_answer", """{"reason":"no_answer"}"""))
                .then(tool("decline_answer", """{"reason":"out_of_scope"}"""))
                .then(text("몰라요."))

            ask(userId, "알려 줘").await()

            assertEquals(5, usageService.quota(userId).used)
        }

        @Test
        fun `답을 받다가 멈춘 질문은 그대로 센다`() {
            val userId = newUser("decline-cancel")
            llm.then(tool("decline_answer", """{"reason":"no_answer"}"""))
                .then(streamUntilCancelled("찾아봤지만 이 병원의 발표 날짜는 공고에 적혀 있지 않았어요. 병원 채용 누리집에서 확인할 수 있어요."))

            val channel = start(userId, "발표 언제야?")
            val events = RecordingSubscriber().also { channel.subscribe(it) }
            waitUntil { channel.openText().isNotEmpty() }
            turnService.cancel(userId, channel.turnId)

            assertEquals("CANCELLED", events.await().terminal().data.path("status").asText())
            assertEquals(1, usageService.quota(userId).used)
        }

        @Test
        fun `세지 않은 질문도 비용은 적는다`() {
            val userId = newUser("decline-cost")
            decline("몰라요.")

            ask(userId, "알려 줘").await()

            val usage = transactionTemplate.execute {
                entityManager.createQuery("SELECT u FROM AssistantDailyUsage u WHERE u.user.id = :userId", AssistantDailyUsage::class.java)
                    .setParameter("userId", userId).singleResult
            }!!
            assertEquals(1, usage.uncountedCount)
            assertTrue(usage.costMicros > 0)
        }

        private fun decline(answer: String) {
            llm.then(tool("decline_answer", """{"reason":"no_answer"}""")).then(text(answer))
        }
    }

    private fun newUser(name: String, joinedDaysAgo: Long = 0): Long = transactionTemplate.execute {
        val user = TestFixtures.user(nickname = name, providerId = "assistant-quota-$name-${System.nanoTime()}").also(entityManager::persist)
        entityManager.flush()
        entityManager.createQuery("UPDATE User u SET u.createdAt = :createdAt WHERE u.id = :id")
            .setParameter("createdAt", clock.now().minusDays(joinedDaysAgo)).setParameter("id", user.id).executeUpdate()
        user.id!!
    }!!.also(userIds::add)

    private fun newPlusUser(name: String, joinedDaysAgo: Long = 0): Long =
        newUser(name, joinedDaysAgo).also { plusSubscriptionWriter.give(it, LocalDate.now().plusDays(1)) }

    private fun use(userId: Long, messages: Int, uncounted: Int = 0, costMicros: Long = 0) = transactionTemplate.executeWithoutResult {
        entityManager.persist(
            AssistantDailyUsage(
                user = entityManager.getReference(User::class.java, userId),
                usageDate = clock.today(),
                messageCount = messages,
                uncountedCount = uncounted,
                costMicros = costMicros,
            )
        )
    }

    /** 오늘 서비스 전체가 쓴 비용을 바꿔 두고 [block] 을 돌린 뒤, 다른 테스트가 보던 값으로 되돌린다 */
    private fun withTodayBudget(costMicros: Long, block: () -> Unit) {
        usageService.record(null, clock.today(), TurnUsage(modelCalls = 1))
        val before = usageService.budgets(clock.today(), clock.today()).single()
        setTodayBudget(costMicros, plusCostMicros = 0)
        try {
            block()
        } finally {
            setTodayBudget(before.costMicros, before.plusCostMicros)
        }
    }

    private fun setTodayBudget(costMicros: Long, plusCostMicros: Long) {
        transactionTemplate.executeWithoutResult {
            entityManager.find(AssistantDailyBudget::class.java, clock.today()).also {
                it.costMicros = costMicros
                it.plusCostMicros = plusCostMicros
            }
        }
        forgetSnapshot()
    }

    /** 서비스 상태는 몇 초 동안 기억한다. 설정을 바꾸면 잊는다 */
    private fun forgetSnapshot() {
        usageService.updateControl(paused = false, pauseMessage = null, clearProviderBlock = true, updatedBy = "test")
    }

    private fun history(userId: Long): AssistantHistoryResponse = turnService.history(userId, null, 20)

    private fun start(userId: Long, text: String) =
        turnService.start(AssistantUserScope.ofVerifiedOwner(userId), AssistantMessageRequest("m-${System.nanoTime()}", text, null, null))

    private fun ask(userId: Long, text: String): RecordingSubscriber = RecordingSubscriber().also { start(userId, text).subscribe(it) }

    private fun waitUntil(timeoutMillis: Long = 10_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "조건이 ${timeoutMillis}ms 안에 맞지 않았다" }
            Thread.sleep(20)
        }
    }
}
