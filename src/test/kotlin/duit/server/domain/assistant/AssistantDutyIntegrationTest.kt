package duit.server.domain.assistant

import com.fasterxml.jackson.databind.JsonNode
import duit.server.application.common.ErrorCode
import duit.server.domain.assistant.config.AssistantConfig
import duit.server.domain.assistant.dto.AssistantMessageRequest
import duit.server.domain.assistant.entity.AssistantMemoryCategory
import duit.server.domain.assistant.entity.AssistantMemorySource
import duit.server.domain.assistant.runtime.AssistantCompactor
import duit.server.domain.assistant.runtime.AssistantLiveHub
import duit.server.domain.assistant.runtime.LiveConnection
import duit.server.domain.assistant.service.AssistantDutyAccess
import duit.server.domain.assistant.service.AssistantException
import duit.server.domain.assistant.service.AssistantMemoryService
import duit.server.domain.assistant.service.AssistantTurnService
import duit.server.domain.assistant.service.AssistantUsageService
import duit.server.domain.assistant.service.AssistantUserScope
import duit.server.domain.assistant.support.AdjustableClock
import duit.server.domain.assistant.support.RecordingSubscriber
import duit.server.domain.assistant.support.ScriptedLlmClient
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.completion
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.fail
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.json
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.text
import duit.server.domain.assistant.support.ScriptedLlmClient.Companion.tool
import duit.server.domain.assistant.support.ScriptedLlmConfig
import duit.server.domain.duty.entity.DutyKind
import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.duty.service.DutySpaceRole
import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncDocumentId
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.llm.ChatMessage
import duit.server.infrastructure.external.llm.ChatRole
import duit.server.infrastructure.external.llm.FinishReason
import duit.server.infrastructure.external.llm.LlmErrorKind
import duit.server.infrastructure.external.llm.LlmException
import duit.server.infrastructure.external.llm.ToolCall
import duit.server.support.CommittedIntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.tuple
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 비서가 내 근무표를 읽는 것: 먼저 묻기, 읽고 답하기, 끄기 */
@TestPropertySource(properties = ["assistant.enabled=true"])
@Import(ScriptedLlmConfig::class)
@DisplayName("AI 비서 근무표 통합")
class AssistantDutyIntegrationTest : CommittedIntegrationTestSupport() {

    @Autowired
    private lateinit var llm: ScriptedLlmClient

    @Autowired
    private lateinit var clock: AdjustableClock

    @Autowired
    private lateinit var turnService: AssistantTurnService

    @Autowired
    private lateinit var usageService: AssistantUsageService

    @Autowired
    private lateinit var memoryService: AssistantMemoryService

    @Autowired
    private lateinit var compactor: AssistantCompactor

    @Autowired
    private lateinit var liveHub: AssistantLiveHub

    @Autowired
    @Qualifier(AssistantConfig.TURN_EXECUTOR)
    private lateinit var turnExecutor: ThreadPoolTaskExecutor

    @BeforeEach
    fun setUp() {
        llm.reset()
        clock.fixed = NOW
        usageService.updateControl(paused = false, pauseMessage = null, clearProviderBlock = true, updatedBy = "test")
    }

    @AfterEach
    fun tearDown() {
        clock.fixed = null
        llm.reset()
    }

    @Nested
    @DisplayName("먼저 묻기")
    inner class AskFirst {

        @Test
        fun `처음 근무를 물으면 읽어도 되는지 묻고 멈춘다`() {
            val nurse = createNurse()
            // 모델이 도구를 부르기 전에 쓴 글은 남기지 않는다
            llm.then { _, listener, _ ->
                listener.onContentDelta(PREAMBLE)
                val call = ToolCall("call-1", "get_my_duties", """{"show":"night"}""")
                completion(ChatMessage(ChatRole.ASSISTANT, content = PREAMBLE, toolCalls = listOf(call)), FinishReason.TOOL_CALLS)
            }

            val events = ask(nurse, "이번 달 나이트 며칠이야?")

            val part = partsOf(nurse).single()
            assertThat(part["type"].asText()).isEqualTo("confirm")
            assertThat(part["text"].asText()).isEqualTo(AssistantDutyAccess.QUESTION)
            assertThat(part["actions"].map { it["label"].asText() to it["style"].asText() }).containsExactly("읽어도 돼요" to "primary")
            assertThat(part["cancel"]["label"].asText()).isEqualTo("안 할래요")
            assertThat(events.terminal().data["status"].asText()).isEqualTo("COMPLETED")
            assertThat(events.terminal().data["quota"]["used"].asInt()).`as`("묻기만 한 것은 세지 않는다").isZero()
            assertThat(llm.turnRequests()).`as`("대답을 듣기 전에는 모델을 더 부르지 않는다").hasSize(1)
            assertThat(isDutyAccessOn(nurse)).isFalse()
        }

        @Test
        fun `읽어도 된다고 하면 같은 자리에서 답한다`() {
            val nurse = createNurse()
            val other = listen(nurse)
            llm.then(tool("get_my_duties", """{"show":"night"}"""))
            ask(nurse, "이번 달 나이트 며칠이야?", id = "q-1")

            val result = press(nurse, "읽어도 돼요")
            assertThat(result["status"].asText()).isEqualTo("DONE")
            assertThat(result["message"].asText()).isEqualTo(AssistantDutyAccess.ALLOWED)
            assertThat(result["resendQuestion"].asBoolean()).isTrue()

            llm.then(tool("get_my_duties", """{"show":"night"}""")).then(text("3월 나이트는 5번이에요."))
            val events = ask(nurse, "이번 달 나이트 며칠이야?", id = "q-1")

            assertThat(events.terminal().data["quota"]["used"].asInt()).isEqualTo(1)
            val turn = turnService.history(nurse, null, 20).items.single()
            assertThat(turn.parts.map { it["type"].asText() }).containsExactly("widget", "text", "suggestions")
            assertThat(turn.parts[1]["text"].asText()).isEqualTo("3월 나이트는 5번이에요.")
            assertThat(other.named("turn").map { it["turnId"].asLong() }).`as`("다른 기기도 이어지는 답에 붙는다").containsExactly(turn.turnId, turn.turnId)
            assertThat(isDutyAccessOn(nurse)).isTrue()
            assertThat(lastPrompt()).`as`("멈췄던 자취는 모델에게 가지 않는다").doesNotContain("대답을 기다린다")

            // 이미 답한 차례에 다시 보내면 그 답을 받을 뿐이다
            val asked = llm.turnRequests().size
            assertThat(ask(nurse, "이번 달 나이트 며칠이야?", id = "q-1").snapshot!!.data["parts"]).hasSize(3)
            assertThat(llm.turnRequests()).hasSize(asked)
            assertThat(press(nurse, "읽어도 돼요", result["actionId"].asText())["alreadyHandled"].asBoolean()).isTrue()
        }

        @Test
        fun `읽지 말라고 하면 그 답을 바꾸고, 다음에 물으면 다시 묻는다`() {
            val nurse = createNurse()
            val other = listen(nurse)
            llm.then(tool("get_my_duties", "{}"))
            val turnId = ask(nurse, "내일 근무 뭐야?", id = "q-1").terminal().data["turnId"].asLong()

            val result = press(nurse, "안 할래요")

            assertThat(result["message"].asText()).isEqualTo(AssistantDutyAccess.DECLINED)
            assertThat(result["resendQuestion"].asBoolean()).isFalse()
            assertThat(partsOf(nurse).map { it["type"].asText() to it["text"].asText() }).containsExactly("text" to AssistantDutyAccess.DECLINED)
            assertThat(turnService.attach(nurse, turnId).parts().single().plainText).`as`("다시 붙어도 고친 답이다").isEqualTo(AssistantDutyAccess.DECLINED)
            assertThat(other.named("history_changed")).hasSize(1)
            assertThat(usageService.quota(nurse).used).isZero()
            assertThat(isDutyAccessOn(nurse)).isFalse()

            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            assertThat(llm.turnRequests()).`as`("거절한 질문은 다시 보내도 이어지지 않는다").hasSize(1)

            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "오프는?")
            assertThat(partsOf(nurse).single()["type"].asText()).isEqualTo("confirm")
        }

        @Test
        fun `대답하기 전에 다시 보내면 묻는 카드에 다시 붙는다`() {
            val nurse = createNurse()
            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")

            val again = ask(nurse, "내일 근무 뭐야?", id = "q-1")

            assertThat(again.snapshot!!.data["parts"].single()["type"].asText()).isEqualTo("confirm")
            assertThat(llm.turnRequests()).hasSize(1)
        }

        @Test
        fun `설정에서 켜면 묻지 않고 읽는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            llm.then(tool("get_my_duties", """{"from":"2027-03-11","to":"2027-03-11"}""")).then(text("내일은 오프예요."))

            ask(nurse, "내일 근무 뭐야?")

            assertThat(partsOf(nurse).map { it["type"].asText() }).containsExactly("text", "suggestions")
            call(HttpMethod.PUT, "/api/v1/assistant/duty-access", nurse, emptyMap<String, Any>()).andExpect(status().isBadRequest)
        }

        @Test
        fun `한꺼번에 이어 보내도 한 번만 답한다`() {
            val nurse = createNurse()
            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            press(nurse, "읽어도 돼요")
            repeat(3) { llm.then(text("내일은 오프예요.")) }

            val results = concurrently(3) { start(nurse, "내일 근무 뭐야?", "q-1").let { RecordingSubscriber().also(it::subscribe).await() } }

            val (answered, refused) = results.partition { it.isSuccess }
            assertThat(answered).isNotEmpty()
            assertThat(refused.map { (it.exceptionOrNull() as AssistantException).errorCode }).allMatch { it == ErrorCode.ASSISTANT_BUSY }
            assertThat(llm.turnRequests()).`as`("묻느라 한 번, 답하느라 한 번").hasSize(2)
            assertThat(usageService.quota(nurse).used).isEqualTo(1)
            assertThat(partsOf(nurse).map { it["text"].asText() }).containsExactly("내일은 오프예요.")
        }

        @Test
        fun `자리가 없어 이어서 답하지 못하면 멈춰 둔 채로 되돌린다`() {
            val nurse = createNurse()
            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            press(nurse, "읽어도 돼요")

            withNoRoomToAnswer {
                val error = assertThrows<AssistantException> { start(nurse, "내일 근무 뭐야?", "q-1") }
                assertThat(error.errorCode).isEqualTo(ErrorCode.ASSISTANT_OVERLOADED)
            }
            assertThat(partsOf(nurse).single()["type"].asText()).isEqualTo("confirm")
            assertThat(usageService.quota(nurse).used).isZero()

            llm.then(text("내일은 오프예요."))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            assertThat(partsOf(nurse).map { it["text"].asText() }).containsExactly("내일은 오프예요.")
        }

        @Test
        fun `읽어도 된다고 한 뒤 설정에서 껐으면, 기다리는 카드를 다시 눌러 켠다`() {
            val nurse = createNurse()
            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            val actionId = press(nurse, "읽어도 돼요")["actionId"].asText()
            allowDuties(nurse, false)

            assertThat(press(nurse, "읽어도 돼요")["resendQuestion"].asBoolean()).isTrue()
            assertThat(isDutyAccessOn(nurse)).isTrue()

            llm.then(text("내일은 오프예요."))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            assertThat(partsOf(nurse).map { it["text"].asText() }).containsExactly("내일은 오프예요.")

            allowDuties(nurse, false)
            press(nurse, "읽어도 돼요", actionId)
            assertThat(isDutyAccessOn(nurse)).`as`("답이 끝난 카드는 설정을 바꾸지 않는다").isFalse()
        }

        @Test
        fun `지난 질문에 이어서 답하는 동안에도 답하는 중인 차례를 알려 준다`() {
            val nurse = createNurse()
            llm.then(tool("get_my_duties", "{}"))
            val waiting = ask(nurse, "내일 근무 뭐야?", id = "q-1").turnId()
            llm.then(text("반가워요!"))
            val latest = ask(nurse, "안녕").turnId()
            press(nurse, "읽어도 돼요", actionIdOf(partsOfTurn(nurse, waiting), "읽어도 돼요"))

            val answering = CountDownLatch(1)
            val seen = CountDownLatch(1)
            llm.then { _, _, _ ->
                answering.countDown()
                seen.await(10, TimeUnit.SECONDS)
                completion(ChatMessage(ChatRole.ASSISTANT, content = "내일은 오프예요."))
            }
            val answer = RecordingSubscriber().also { start(nurse, "내일 근무 뭐야?", "q-1").subscribe(it) }
            try {
                assertThat(answering.await(10, TimeUnit.SECONDS)).isTrue()
                assertThat(turnService.status(nurse, null).runningTurnId).isEqualTo(waiting)
                val hello = turnService.liveHello(nurse)
                assertThat(hello["latestTurnId"].asLong() to hello["runningTurnId"].asLong()).isEqualTo(latest to waiting)
            } finally {
                seen.countDown()
            }

            answer.await()
            assertThat(turnService.status(nurse, null).runningTurnId).isNull()
            assertThat(turnService.liveHello(nurse)["runningTurnId"].isNull).isTrue()
        }

        @Test
        fun `이어서 답할 때는 기다리는 동안 위젯에 넣은 값까지 알린다`() {
            val nurse = createNurse()
            llm.then(tool("render_widget", CHECKLIST)).then(text("하나씩 해 봐요."))
            val listTurn = ask(nurse, "오늘 할 일 정리해 줘").turnId()
            saveInputs(nurse, listTurn, "run")
            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            assertThat(lastQuestion()).contains("[위젯 입력", "운동").doesNotContain("청소")

            saveInputs(nurse, listTurn, "run", "clean")
            press(nurse, "읽어도 돼요")
            llm.then(text("내일은 오프예요."))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            assertThat(lastQuestion()).contains("[위젯 입력", "운동", "청소")

            llm.then(text("좋아요!"))
            ask(nurse, "고마워")
            assertThat(lastQuestion()).`as`("알린 값은 다시 붙이지 않는다").doesNotContain("[위젯 입력")
        }

        @Test
        fun `어제 멈춘 질문에 오늘 답하면 오늘을 기준으로 읽는다`() {
            val nurse = createNurse()
            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")
            press(nurse, "읽어도 돼요")

            clock.fixed = NOW.plusDays(1)
            llm.then(text("내일은 데이예요."))
            ask(nurse, "내일 근무 뭐야?", id = "q-1")

            assertThat(lastPrompt()).contains("[2027-03-11 12:00 (목) KST]")
        }
    }

    @Nested
    @DisplayName("읽고 답하기")
    inner class Reading {

        @Test
        fun `기간 안의 근무를 세고 지금 근무와 다음 근무, 긴 오프를 함께 준다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            saveDocument(nurse, "wakeAlarmSettings", """{"commuteMinutes":35,"earlyMinutes":20}""")

            clock.fixed = LocalDate.of(2027, 3, 11).atTime(2, 0)
            val result = readDuties(nurse, """{"show":"night"}""")

            assertThat(result["from"].asText() to result["to"].asText()).isEqualTo("2027-03-01" to "2027-03-31")
            assertThat(result["rosterUntil"].asText()).isEqualTo("2027-03-27")
            assertThat(result["counts"]["night"].toString())
                .isEqualTo("""{"total":5,"finished":2,"left":3,"nextLeft":"2027-03-10","inProgress":true}""")
            assertThat(result["counts"]["off"]["total"].asInt()).isEqualTo(7)
            assertThat(result["counts"]["evening"]["total"].asInt()).`as`("한 번도 없어도 0 이라고 알려 준다").isZero()
            assertThat(result["counts"].has("education")).isFalse()
            assertThat(result["daysWithoutDuty"].asInt()).isEqualTo(31 - 15)
            assertThat(result["current"].toString()).isEqualTo(
                """{"date":"2027-03-10","weekday":"수","inDays":-1,"kind":"night","duty":"나이트","start":"23:00","end":"07:00","endsNextDay":true}"""
            )
            assertThat(result["next"].toString()).isEqualTo(
                """{"date":"2027-03-14","weekday":"일","inDays":3,"kind":"day","duty":"데이","start":"07:00","end":"15:00","leaveHomeAt":"06:05"}"""
            )
            assertThat(result["longOff"].toString()).isEqualTo(
                """{"from":"2027-03-11","to":"2027-03-13","days":3,"ongoing":true,"daysLeft":3,"note":"11일은 나이트 뒤 회복일이라 온전히 쉬는 건 2일이에요",""" +
                    """"dutyAfter":{"date":"2027-03-14","weekday":"일","inDays":3,"kind":"day","duty":"데이","start":"07:00","end":"15:00"}}"""
            )
            assertThat(result["days"]).hasSize(15)
            assertThat(result["days"][0].toString())
                .isEqualTo("""{"date":"2027-03-03","weekday":"수","kind":"night","duty":"나이트","start":"23:00","end":"07:00","endsNextDay":true}""")

            val widget = partsOf(nurse).first()
            assertThat(widget["widget"]["title"].asText()).isEqualTo("3월 나이트")
            assertThat(widget["widget"]["root"].toString()).isEqualTo(
                """{"type":"duty_month","month":"2027-03","kind":"night","today":"2027-03-11",""" +
                    """"finished":["2027-03-03","2027-03-04"],"left":["2027-03-10","2027-03-24","2027-03-25"]}"""
            )
            assertThat(widget["fallbackText"].asText()).isEqualTo("3월 나이트 5번: 3, 4, 10, 24, 25일")
            assertThat(suggestionsOf(nurse)).containsExactly("다음 긴 오프는 언제야?", "내일 근무 뭐야?")
        }

        @Test
        fun `며칠만 물으면 날마다 집에서 나설 시각을 주고, 마지막 날이 쉬는 날이면 그 뒤 근무도 준다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            saveDocument(nurse, "wakeAlarmSettings", """{"commuteMinutes":40,"earlyMinutes":0}""")

            val result = readDuties(nurse, """{"from":"2027-03-10","to":"2027-03-11"}""")

            assertThat(result["days"].map { it["date"].asText() to it.path("leaveHomeAt").asText() })
                .containsExactly("2027-03-10" to "22:20", "2027-03-11" to "")
            assertThat(result["nextAfterPeriod"]["date"].asText()).isEqualTo("2027-03-14")
            assertThat(partsOf(nurse).map { it["type"].asText() }).containsExactly("text", "suggestions")
            assertThat(suggestionsOf(nurse)).containsExactly("이번 달 나이트 며칠이야?", "다음 긴 오프는 언제야?")
        }

        @Test
        fun `자정 무렵에 시작하는 근무는 전날 나선다고 알려 준다`() {
            val nurse = createNurse(11 to "mid")
            createDutyType(nurse, "mid", DutyTypeDetail(letter = "M", name = "심야", kind = DutyKind.NIGHT, startMinute = 30, endMinute = 510))
            allowDuties(nurse, true)
            saveDocument(nurse, "wakeAlarmSettings", """{"commuteMinutes":40,"earlyMinutes":30}""")

            assertThat(readDuties(nurse, "{}")["next"]["leaveHomeAt"].asText()).isEqualTo("전날 23:20")
        }

        @Test
        fun `시각을 정하지 않은 근무도 다음 근무로 알려 준다`() {
            val nurse = createNurse(12 to "x", 14 to "D")
            createDutyType(nurse, "x", DutyTypeDetail(letter = "X", name = "외래", kind = DutyKind.DAY))
            allowDuties(nurse, true)

            assertThat(readDuties(nurse, "{}")["next"].toString())
                .isEqualTo("""{"date":"2027-03-12","weekday":"금","inDays":2,"kind":"day","duty":"외래"}""")
        }

        @Test
        fun `며칠만 물으면 한 달 달력을 그리지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"from":"2027-03-01","to":"2027-03-10","show":"night"}""")

            assertThat(result["counts"]["night"]["total"].asInt()).isEqualTo(3)
            assertThat(partsOf(nurse).map { it["type"].asText() }).containsExactly("text", "suggestions")
        }

        @Test
        fun `위젯을 더 띄울 자리가 없어도 근무는 읽어 준다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            repeat(4) { llm.then(tool("render_widget", CHECKLIST)) }

            val result = readDuties(nurse, """{"show":"night"}""")

            assertThat(result["counts"]["night"]["total"].asInt()).isEqualTo(5)
            assertThat(partsOf(nurse).count { it["type"].asText() == "widget" }).isEqualTo(4)
        }

        @Test
        fun `알람 설정을 한 번도 고치지 않았으면 나설 시각을 지어내지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)

            assertThat(readDuties(nurse, """{"from":"2027-03-10","to":"2027-03-11"}""").toString()).doesNotContain("leaveHomeAt")
        }

        @Test
        fun `긴 오프를 물으면 앞뒤 근무와 함께 그린다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"show":"long_off"}""")

            assertThat(result["longOff"]["startsInDays"].asInt()).isEqualTo(1)
            val widget = partsOf(nurse).first()["widget"]
            assertThat(widget["title"].asText()).isEqualTo("3일 쉬어요")
            assertThat(widget["root"]["strip"].map { it["date"].asText() to it["letter"].asText() }).containsExactly(
                "2027-03-10" to "N", "2027-03-11" to "O", "2027-03-12" to "연", "2027-03-13" to "O", "2027-03-14" to "D",
            )
            assertThat(suggestionsOf(nurse)).containsExactly("이번 달 나이트 며칠이야?")
        }

        @Test
        fun `사흘 넘게 쉬는 때가 없으면 가장 긴 것을 준다`() {
            val nurse = createNurse(10 to "D", 11 to "O", 12 to "O", 13 to "D", 14 to "O")
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"show":"long_off"}""")

            assertThat(result["longOff"].isNull).isTrue()
            assertThat(result["longestOff"].toString()).isEqualTo(
                """{"from":"2027-03-11","to":"2027-03-12","days":2,"startsInDays":1,""" +
                    """"dutyAfter":{"date":"2027-03-13","weekday":"토","inDays":3,"kind":"day","duty":"데이","start":"07:00","end":"15:00"}}"""
            )
            assertThat(result["note"].asText()).startsWith("지금 넣은 근무표(2027-03-14까지)에는 3일 이상 이어 쉬는 때가 없다고 하고")
            assertThat(partsOf(nurse).map { it["type"].asText() }).containsExactly("text", "suggestions")
        }

        @Test
        fun `휴가 이름과 알람 설정은 모델에게 보내지 않는다`() {
            val nurse = createNurse(10 to "sk", 11 to "sl", 12 to "hf", 13 to "em")
            allowDuties(nurse, true)
            saveDocument(nurse, "wakeAlarmSettings", """{"commuteMinutes":47,"earlyMinutes":13}""")

            val result = readDuties(nurse, "{}")

            assertThat(result["days"].map { it["duty"].asText() }).containsExactly("휴가", "휴가", "하루의 일부만 쉬는 휴가", "오프")
            assertThat(result["counts"]["off"]["total"].asInt()).isEqualTo(4)
            assertThat(result.toString()).doesNotContain("병가", "수면", "응급", "47")
        }

        @Test
        fun `누구의 근무표인지는 모델이 고를 수 없다`() {
            val nurse = createNurse(10 to "D")
            val other = createNurse(10 to "N", 11 to "N")
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"userId":$other,"from":"2027-03-01","to":"2027-03-31"}""")

            assertThat(result["counts"]["night"]["total"].asInt()).isZero()
            assertThat(result["counts"]["day"]["total"].asInt()).isEqualTo(1)
        }

        @Test
        fun `스크립트에서도 읽어도 된다고 한 뒤에만 읽는다`() {
            val nurse = createNurse()
            val script = """{"code":"return duit.getMyDuties({from:'2027-03-01', to:'2027-03-31'}).counts.night.total"}"""

            llm.then(tool("run_script", script)).then(text("아직 읽지 못했어요."))
            ask(nurse, "나이트 세어 줘")
            assertThat(toolResults().single()["ok"].asBoolean()).isFalse()
            assertThat(toolResults().single()["error"].asText()).contains("get_my_duties 를 바로 부르세요")

            allowDuties(nurse, true)
            llm.then(tool("run_script", script)).then(text("5번이에요."))
            ask(nurse, "나이트 세어 줘")
            assertThat(toolResults().last()["result"].asInt()).isEqualTo(5)
            assertThat(partsOf(nurse).map { it["type"].asText() }).`as`("스크립트는 화면에 아무것도 띄우지 않는다").containsExactly("text")

            llm.then(tool("run_script", script.replace("2027-03-", "2027-04-").replace("04-31", "04-30"))).then(text("4월은 아직 없어요."))
            ask(nurse, "4월은?")
            assertThat(toolResults().last()["result"].asInt()).`as`("넣은 근무가 없는 달도 같은 모양으로 받는다").isZero()
        }

        @ParameterizedTest
        @CsvSource(
            delimiter = '|',
            textBlock = """
            {"from":"2027-03-10","to":"2027-03-01"} | from 은 to 보다 늦을 수 없습니다
            {"from":"2027-01-01","to":"2028-02-01"} | 한 번에 366일까지 볼 수 있습니다
            {"from":"0001-01-01","to":"0001-01-31"} | 2000년부터 2100년까지 볼 수 있습니다
            {"from":"3월"}                           | from 은(는) YYYY-MM-DD 형식이어야 합니다
            {"show":"salary"}                       | show 는 night, day, evening, off, education, call, long_off 중 하나입니다""",
        )
        fun `잘못 물으면 까닭을 돌려준다`(arguments: String, message: String) {
            val nurse = createNurse()
            allowDuties(nurse, true)

            assertThat(readDuties(nurse, arguments)["error"].asText()).isEqualTo(message)
        }

        @Test
        fun `앞의 답이 길어도 두 달 치 근무를 하루도 빠뜨리지 않는다`() {
            val nurse = createUser()
            val letters = listOf("D", "E", "N", "O")
            val first = LocalDate.of(2027, 3, 1)
            createDuties(nurse, *Array(62) { first.plusDays(it.toLong()) to letters[it % 4] })
            allowDuties(nurse, true)
            llm.then(tool("get_my_duties", "{}")).then(text("쉬는 날에는 푹 쉬어요. ".repeat(200)))
            ask(nurse, "이번 달 근무 어때?")

            val result = readDuties(nurse, """{"from":"2027-03-01","to":"2027-05-01"}""")

            assertThat(result["days"]).hasSize(62)
            assertThat(result["previousAnswer"]["answer"].asText()).hasSizeBetween(1_000, 1_500)
            assertThat(result.has("truncated")).isFalse()
        }

        @Test
        fun `지난해처럼 먼 기간도 센다`() {
            val nurse = createNurse()
            createDuties(nurse, LocalDate.of(2026, 3, 2) to "N", LocalDate.of(2026, 3, 3) to "N")
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"from":"2026-03-01"}""")

            assertThat(result["to"].asText()).isEqualTo("2026-03-31")
            assertThat(result["counts"]["night"].toString()).isEqualTo("""{"total":2,"finished":2,"left":0}""")
            assertThat(result["next"]["date"].asText()).`as`("다음 근무는 늘 지금을 기준으로 준다").isEqualTo("2027-03-10")
        }
    }

    @Nested
    @DisplayName("근무표가 없을 때")
    inner class NoRoster {

        @ParameterizedTest
        @CsvSource(
            "NURSE,   사진 한 장이면, true",
            "STUDENT, 입사하면,      false",
            "WAITING, 발령 나면,     false",
            ",        알 수 없다고만, false",
        )
        fun `읽어도 되는지 묻지 않고 바로 답하며, 횟수에 넣지 않는다`(role: DutySpaceRole?, words: String, offersImport: Boolean) {
            val userId = createUser()
            role?.let { saveDocument(userId, "dutySpaceSettings", """{"role":"$it"}""") }

            val result = readDuties(userId, "{}")

            assertThat(result["hasRoster"].asBoolean()).isFalse()
            assertThat(result["note"].asText()).contains(words)
            assertThat(partsOf(userId).map { it["type"].asText() })
                .containsExactly(*(if (offersImport) arrayOf("widget") else emptyArray()), "text", "notice")
            assertThat(usageService.quota(userId).used).isZero()
        }

        @Test
        fun `그 달 근무표만 없으면 넣는 버튼을 띄우고 센다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"from":"2027-04-01","to":"2027-04-30","show":"night"}""")

            assertThat(result["daysWithDuty"].asInt()).isZero()
            assertThat(result["note"].asText()).startsWith("4월 근무표가 아직 없다고 한다")
            val widget = partsOf(nurse).first()
            assertThat(widget["widget"]["root"].toString()).isEqualTo("""{"type":"duty_import"}""")
            assertThat(partsOf(nurse).map { it["type"].asText() }).containsExactly("widget", "text")
            assertThat(usageService.quota(nurse).used).isEqualTo(1)
        }

        @Test
        fun `하루만 비었으면 그 달 근무표가 없다고 하지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)

            val result = readDuties(nurse, """{"from":"2027-03-16","to":"2027-03-16"}""")

            assertThat(result["note"].asText()).isEqualTo("그날은 근무표가 아직 없다고 한다. 넣는 버튼은 화면에 띄웠다")
            assertThat(result["next"]["date"].asText()).isEqualTo("2027-03-10")
            assertThat(partsOf(nurse).first()["widget"]["root"].toString()).isEqualTo("""{"type":"duty_import"}""")
        }

        @Test
        fun `스크립트에서 부르면 도구를 바로 부르게 한다`() {
            val nurse = createUser()
            llm.then(tool("run_script", """{"code":"return duit.getMyDuties({}).counts.night.total"}""")).then(text("근무표가 없어요."))

            ask(nurse, "나이트 세어 줘")

            assertThat(toolResults().single()["error"].asText()).contains("넣어 둔 근무표가 없습니다", "get_my_duties 를 바로 부르세요")
        }

        @Test
        fun `지난 근무뿐이면 긴 오프를 묻는 말에 근무표가 없다고 한다`() {
            val nurse = createNurse(1 to "O", 2 to "O", 3 to "O")
            allowDuties(nurse, true)

            assertThat(readDuties(nurse, """{"show":"long_off"}""")["note"].asText()).startsWith("오늘 뒤로는 근무표가 아직 없다고 한다")
        }
    }

    @Nested
    @DisplayName("근무표를 보고 한 답")
    inner class NotKept {

        @Test
        fun `화면에만 남고, 이어서 물으면 근무표와 함께 다시 준다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            answerFromDuties(nurse)
            assertThat(partsOf(nurse).last { it["type"].asText() == "text" }["text"].asText()).isEqualTo(ANSWER)

            llm.then(text("반가워요!"))
            ask(nurse, "안녕")
            assertThat(lastPrompt()).contains(QUESTION, "(근무표를 보고 답했다)").doesNotContain(ANSWER, "2027-03-24")

            val followUp = readDuties(nurse, """{"from":"2027-04-01","to":"2027-04-30","show":"night"}""")
            assertThat(followUp["previousAnswer"]["question"].asText()).isEqualTo(QUESTION)
            assertThat(followUp["previousAnswer"]["answer"].asText()).contains(ANSWER, "[위젯] 3월 나이트 5번")
        }

        @Test
        fun `하루가 지난 답은 다시 주지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            answerFromDuties(nurse)

            clock.fixed = NOW.plusDays(1).plusMinutes(1)
            assertThat(readDuties(nurse, "{}").has("previousAnswer")).isFalse()
        }

        @Test
        fun `끄면 바로 다시 묻고, 그 전에 한 답도 꺼내지 못한다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            answerFromDuties(nurse)
            allowDuties(nurse, false)

            llm.then(tool("search_conversation", """{"query":"나이트"}""")).then(text("찾지 못했어요."))
            ask(nurse, "아까 나이트가 몇 번이라고 했지?")
            assertThat(toolResults().last()["count"].asInt()).isZero()

            llm.then(tool("get_my_duties", "{}"))
            ask(nurse, "그럼 다시 세어 줘")
            assertThat(partsOf(nurse).single()["type"].asText()).isEqualTo("confirm")
            assertThat(llm.requests.drop(2).flatMap { it.messages }.map { it.content.orEmpty() }).noneMatch { ANSWER in it }
        }

        @Test
        fun `읽기 전에 한 일은 다음 대화에 남고, 읽은 뒤에 한 일은 남지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            llm.then(tool("search_events", """{"keyword":"심포지엄"}"""))
                .then { _, _, _ ->
                    val calls = listOf(ToolCall("c-1", "get_my_duties", "{}"), ToolCall("c-2", "search_conversation", """{"query":"세미나"}"""))
                    completion(ChatMessage(ChatRole.ASSISTANT, toolCalls = calls), FinishReason.TOOL_CALLS)
                }
                .then(tool("search_events", """{"keyword":"보수교육","startDate":"2027-03-11"}"""))
                .then(text("쉬는 11일에 갈 만한 행사예요."))
            ask(nurse, "쉬는 날 갈 만한 행사 찾아 줘")

            llm.then(text("네!"))
            ask(nurse, "고마워")

            val history = llm.turnRequests().last().messages.dropLast(1).filter { it.role != ChatRole.SYSTEM }
            assertThat(history.map { it.role }).containsExactly(
                ChatRole.USER, ChatRole.ASSISTANT, ChatRole.TOOL, ChatRole.ASSISTANT, ChatRole.TOOL, ChatRole.TOOL, ChatRole.ASSISTANT,
            )
            assertThat(history[1].toolCalls.single().arguments).contains("심포지엄")
            assertThat(history[4].content).contains("previousAnswer").doesNotContain("counts")
            assertThat(history[5].content).`as`("함께 부른 다른 도구의 결과는 그대로다").isEqualTo("""{"count":0,"items":[]}""")
            assertThat(lastPrompt()).doesNotContain("보수교육", "2027-03-11", "쉬는 11일")
        }

        @Test
        fun `스크립트로 읽은 답과 쓰다 끊긴 답도 남지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            llm.then(tool("run_script", """{"code":"return {nights: duit.getMyDuties({}).counts.night.total * 100}"}""")).then(text(ANSWER))
            ask(nurse, "나이트 세어 줘")
            llm.then(tool("get_my_duties", "{}")).then { _, listener, _ ->
                listener.onContentDelta("$ANSWER 그중 네 번은 벌써 지났고 이제 한 번 남았어요. 그 전에 사흘을 쉬니까 낮과 밤을 천천히 바꿔 보세요.")
                throw LlmException(LlmErrorKind.TIMEOUT, "끊김", afterVisibleOutput = true)
            }
            ask(nurse, "다시 세어 줘")
            assertThat(partsOf(nurse).first()["text"].asText()).`as`("화면에는 끊긴 데까지 남는다").startsWith(ANSWER)

            llm.then(text("네!"))
            ask(nurse, "고마워")

            assertThat(lastPrompt()).contains("나이트 세어 줘", "다시 세어 줘").doesNotContain(ANSWER, "\"nights\"")
        }

        @Test
        fun `요약과 기억에 남지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            repeat(2) {
                answerFromDuties(nurse)
                llm.thenCompaction(if (it == 0) json("""{"summary":"- 근무를 물었다"}""") else fail(LlmErrorKind.OVERLOADED))
                compactor.compactNow(nurse, clock.today(), 0, 0)
            }

            val transcript = llm.compactionRequests().first().messages.last().content!!
            assertThat(transcript).contains(QUESTION, "(근무표를 보고 답했다. 답은 남기지 않는다)").doesNotContain(ANSWER, "get_my_duties", "2027-03-24")
            llm.then(text("네!"))
            ask(nurse, "안녕")
            assertThat(lastPrompt()).`as`("모델 없이 만든 요약에도 없다").contains(QUESTION).doesNotContain(ANSWER)
        }

        @Test
        fun `읽은 뒤에는 새로 기억하지 않는다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            val remember = """{"category":"SITUATION","content":"3월 11일부터 사흘 쉰다"}"""

            llm.then(tool("get_my_duties", "{}")).then(tool("remember", remember)).then(text("근무는 물을 때마다 다시 볼게요."))
            ask(nurse, "내 오프 기억해 줘")
            assertThat(toolResults().last()["error"].asText()).startsWith("근무표를 본 답에서는 기억을 저장하지 않습니다")
            assertThat(memoryService.list(nurse)).isEmpty()

            llm.then(tool("remember", """{"category":"GOAL","content":"이직 준비"}""")).then(text("기억할게요."))
            ask(nurse, "이직 준비 중이야")
            assertThat(memoryService.list(nurse).map { it.content }).`as`("다음 질문부터는 다시 기억한다").containsExactly("이직 준비")
        }

        @Test
        fun `그 답의 위젯에 넣은 값도 다음 질문에 붙이지 않고, 이어서 물을 때만 준다`() {
            val nurse = createNurse()
            allowDuties(nurse, true)
            llm.then(tool("get_my_duties", "{}")).then(tool("render_widget", CHECKLIST)).then(text("쉬는 날에 하나씩 해 봐요."))
            val planTurn = ask(nurse, "오프에 할 일 짜 줘").turnId()
            saveInputs(nurse, planTurn, "run")

            llm.then(text("반가워요!"))
            ask(nurse, "안녕")
            assertThat(lastPrompt()).doesNotContain("운동")

            assertThat(readDuties(nurse, "{}")["previousAnswer"]["widgetInputs"].asText()).contains("운동")
        }

        private fun answerFromDuties(userId: Long) {
            llm.then(tool("get_my_duties", """{"show":"night"}""")).then(text(ANSWER))
            ask(userId, QUESTION)
        }
    }

    @Nested
    @DisplayName("추천 질문")
    inner class Suggestions {

        @Test
        fun `근무 공간에서 고른 역할에 맞춘다`() {
            val nurse = createNurse()
            memoryService.save(nurse, AssistantMemoryCategory.GOAL, "이직", AssistantMemorySource.USER)

            val suggestions = turnService.status(nurse, null).suggestions

            assertThat(suggestions).extracting("label", "text").containsExactly(
                tuple("나이트 횟수", "이번 달 나이트 며칠이야?"),
                tuple("수액 계산기", "수액 주입 속도 계산기 만들어줘"),
                tuple("행사 찾기", "이번 달 간호 행사 알려줘"),
                tuple("O/X 퀴즈", "간호 O/X 퀴즈 3문제 내줘"),
            )
        }
    }

    /** 3월: 3·4일 나이트, 5·6일 오프, 8·9일 데이, 10일 나이트, 11~13일 쉼, 14일 데이, 24·25일 나이트, 26·27일 오프 */
    private fun createNurse(vararg roster: Pair<Int, String> = ROSTER): Long = createUser("간호사").also { userId ->
        saveDocument(userId, "dutySpaceSettings", """{"role":"NURSE"}""")
        createDuties(userId, *roster.map { (day, typeId) -> LocalDate.of(2027, 3, day) to typeId }.toTypedArray())
    }

    private fun saveDocument(userId: Long, collection: String, body: String) = transactionTemplate.executeWithoutResult {
        entityManager.persist(SyncDocument(SyncDocumentId(userId, collection, "main"), entityManager.getReference(User::class.java, userId), body))
    }

    private fun createDutyType(userId: Long, typeId: String, detail: DutyTypeDetail) = transactionTemplate.executeWithoutResult {
        entityManager.persist(DutyType(DutyTypeId(userId, typeId), entityManager.getReference(User::class.java, userId), detail))
    }

    private fun allowDuties(userId: Long, allowed: Boolean) {
        call(HttpMethod.PUT, "/api/v1/assistant/duty-access", userId, mapOf("allowed" to allowed)).andExpect(status().isNoContent)
    }

    private fun isDutyAccessOn(userId: Long): Boolean = call(HttpMethod.GET, "/api/v1/assistant/status", userId).json()["dutyAccess"].asBoolean()

    /** 모델이 [arguments] 로 근무표를 읽게 하고, 도구가 모델에게 준 것을 본다 */
    private fun readDuties(userId: Long, arguments: String): JsonNode {
        llm.then(tool("get_my_duties", arguments)).then(text("답이에요."))
        ask(userId, "근무 알려줘")
        return toolResults().last()
    }

    /** 모델이 마지막으로 받은 도구 결과들 */
    private fun toolResults(): List<JsonNode> =
        llm.turnRequests().last().messages.filter { it.role == ChatRole.TOOL }.map { objectMapper.readTree(it.content) }

    private fun lastPrompt(): String = llm.turnRequests().last().messages.joinToString("\n") { it.content.orEmpty() + it.toolCalls }

    /** 모델이 마지막으로 받은 질문 (앱이 붙인 머리말까지) */
    private fun lastQuestion(): String = llm.turnRequests().last().messages.last { it.role == ChatRole.USER }.content!!

    /** 묻는 카드의 버튼을 누른다 */
    private fun press(userId: Long, label: String, actionId: String = actionIdOf(partsOf(userId), label)): JsonNode =
        call(HttpMethod.POST, "/api/v1/assistant/actions/$actionId", userId).andExpect(status().isOk).json()

    private fun actionIdOf(parts: List<JsonNode>, label: String): String {
        val card = parts.single { it["type"].asText() == "confirm" }
        return (card["actions"].toList() + listOf(card["cancel"])).single { it["label"].asText() == label }["actionId"].asText()
    }

    private fun partsOf(userId: Long): List<JsonNode> = turnService.history(userId, null, 1).items.single().parts.toList()

    private fun partsOfTurn(userId: Long, turnId: Long): List<JsonNode> =
        turnService.history(userId, null, 20).items.single { it.turnId == turnId }.parts.toList()

    /** [CHECKLIST] 위젯에서 [done] 에 체크한다 */
    private fun saveInputs(userId: Long, turnId: Long, vararg done: String) {
        val widgetId = partsOfTurn(userId, turnId).single { it["type"].asText() == "widget" }["widget"]["id"].asText()
        val inputs = mapOf("state" to mapOf("done" to done.toList()))
        call(HttpMethod.PUT, "/api/v1/assistant/turns/$turnId/widgets/$widgetId/inputs", userId, mapOf("inputs" to inputs)).andExpect(status().isOk)
    }

    private fun RecordingSubscriber.turnId(): Long = terminal().data["turnId"].asLong()

    private fun suggestionsOf(userId: Long): List<String> =
        partsOf(userId).single { it["type"].asText() == "suggestions" }["items"].map { it["text"].asText() }

    private fun start(userId: Long, text: String, id: String) =
        turnService.start(AssistantUserScope.ofVerifiedOwner(userId), AssistantMessageRequest(id, text, null, null))

    private fun ask(userId: Long, text: String, id: String = "m-${System.nanoTime()}"): RecordingSubscriber =
        RecordingSubscriber().also { start(userId, text, id).subscribe(it) }.await()

    /** 다른 사람들의 차례로 가득 찬 동안 [block] 을 한다 */
    private fun withNoRoomToAnswer(block: () -> Unit) {
        val release = CountDownLatch(1)
        val started = CountDownLatch(turnExecutor.maxPoolSize)
        repeat(turnExecutor.maxPoolSize) { turnExecutor.execute { started.countDown(); release.await() } }
        try {
            started.await()
            block()
        } finally {
            release.countDown()
        }
    }

    private fun listen(userId: Long) = RecordingLive().also { liveHub.connect(userId, it) }

    private class RecordingLive : LiveConnection {
        override val device = null
        private val events = CopyOnWriteArrayList<Pair<String, JsonNode>>()

        override fun send(name: String, data: JsonNode): Boolean = events.add(name to data)

        override fun heartbeat() = true

        override fun complete() = Unit

        fun named(name: String): List<JsonNode> = events.filter { it.first == name }.map { it.second }
    }

    companion object {
        private val NOW: LocalDateTime = LocalDate.of(2027, 3, 10).atTime(12, 0)
        private const val QUESTION = "이번 달 나이트 며칠이야?"
        private const val ANSWER = "3월 나이트는 다섯 번이에요."
        private const val CHECKLIST = """{"widget":{"title":"할 일","state":{"done":[]},"root":{"type":"checklist","bind":"done",""" +
            """"items":[{"id":"run","label":"운동"},{"id":"clean","label":"청소"}]}}}"""
        private const val PREAMBLE = "잠시만요, 이번 달 근무를 먼저 살펴보고 나이트가 며칠인지 세어서 알려 드릴게요. 조금만 기다려 주세요."
        private val ROSTER = arrayOf(
            3 to "N", 4 to "N", 5 to "O", 6 to "O", 8 to "D", 9 to "D", 10 to "N", 11 to "O", 12 to "V", 13 to "O", 14 to "D",
            24 to "N", 25 to "N", 26 to "O", 27 to "O",
        )
    }
}
