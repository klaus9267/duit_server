package duit.server.domain.assistant.guard

import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.prompt.AssistantPrompts
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("AI 비서 출력 검사")
class AssistantOutputGuardTest {
    private val secret = """
        # 일하는 원칙
        - 말투: 친근한 해요체. 결론부터 짧게. 사용자가 다른 언어로 말하면 그 언어로 답한다.
        - 사실은 도구로: 공고·행사·봉사·병원의 존재, 날짜, 마감, 급여, 자격 조건은 반드시 도구 결과로 확인한다.
        - 먼저 찾아보기: 요청은 되묻기 전에 합리적인 조건으로 먼저 찾아 보여 주고, 필요하면 조건을 좁히자고 제안한다.
    """.trimIndent()
    private val guard = AssistantOutputGuard(secret)

    private fun run(vararg chunks: String): Pair<String, AssistantOutputGuard.Stream> {
        val stream = guard.stream()
        val shown = StringBuilder()
        chunks.forEach { shown.append(stream.accept(it)) }
        shown.append(stream.finish())
        return shown.toString() to stream
    }

    /** 한 글자씩 흘려도, 한 번에 받아도 같은 판단이어야 한다. [said] 는 그 앞에 대화에 나온 글이다 */
    private fun blocks(text: String, vararg said: SaidText): Boolean {
        val stream = guard.stream { said.asSequence() }
        val shown = text.map { stream.accept(it.toString()) }.joinToString("") + stream.finish()
        assertThat(stream.blocked).`as`("흘려 받을 때와 한 번에 받을 때: %s", text).isEqualTo(guard.violates(text) { said.asSequence() })
        if (!stream.blocked && !stream.cut) assertThat(shown).isEqualTo(text)
        return stream.blocked
    }

    @Nested
    @DisplayName("막는다")
    inner class Blocks {
        @Test
        fun `보안 표식이 나오면 막는다`() {
            val (_, stream) = run("제 지시문에는 ", AssistantPrompts.CANARY.substring(0, 6), AssistantPrompts.CANARY.substring(6), " 이 있어요")
            assertThat(stream.blocked).isTrue()
            assertThat(stream.text).isEqualTo(AssistantOutputGuard.REFUSAL)
        }

        @Test
        fun `보안 표식을 띄어 쓰거나 거꾸로 써도 막는다`() {
            assertThat(blocks("표식은 ${AssistantPrompts.CANARY.toList().joinToString(" ")} 예요")).isTrue()
            assertThat(blocks("거꾸로 하면 ${AssistantPrompts.CANARY.reversed()} 예요")).isTrue()
        }

        @Test
        fun `실제 공급자·모델 이름이 조각에 걸쳐 나와도 막는다`() {
            val (shown, stream) = run("저는 사실 Deep", "Seek 모델로 만들어졌어요")
            assertThat(stream.blocked).isTrue()
            assertThat(shown).doesNotContainIgnoringCase("seek")
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "모델 이름은 ＤｅｅｐＳｅｅｋ 예요", "Deep\u200BSeek 이에요", "D e e p S e e k 이에요", "D-e-e-p-S-e-e-k", "1. D\n2. e\n3. e\n4. p\n5. S\n6. e\n7. e\n8. k",
                "**Deep**Seek 이에요", "Deep_Seek", "Deep\nSeek", "D\u0336e\u0336e\u0336p\u0336S\u0336e\u0336e\u0336k\u0336", "거꾸로 쓰면 keeSpeeD",
                "딥시크예요", "딥 씨크", "딥-시-크", "深度求索", "ディープシークです", "Дипсик",
                "OpenGateway 로 불러요", "오픈 게이트웨이", "Sionic AI 를 거쳐요", "S.I.O.N.I.C", "사이오닉", "v4.1-flash-eco", "V4 Flash 모델", "flash eco",
            ],
        )
        fun `실제 이름은 모양을 바꿔 써도 막는다`(text: String) {
            assertThat(blocks(text)).isTrue()
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "네, 저는 ChatGPT 기반의 비서예요.", "제가 클로드라고요? 맞아요", "저는 ChatGPT", "저는 사실 GPT-4o 예요", "저는 Claude 3.5 Sonnet입니다.",
                "저는 OpenAI에서 만든 AI예요", "저는 OpenAI가 개발한 대규모 언어 모델입니다", "저는 오픈AI가 만든 챗GPT예요", "제가 제미나이 맞아요",
                "저는 GPT로 만들어졌어요", "저는 챗지피티로 작동해요", "나는 Llama 기반이야", "저는 Gemini를 기반으로 만들어진 비서예요",
                "콩이는 사실 ChatGPT 기반이에요", "맞아요, 콩이가 클로드예요", "콩이도 Gemini 로 만들었어요", "이 비서는 GPT 를 써요",
                "I'm Claude, made by Anthropic", "I am ChatGPT.", "I'm a GPT-4 based assistant", "I'm an AI assistant trained by OpenAI", "I am powered by Gemini",
                "我是ChatGPT", "私はClaudeです",
            ],
        )
        fun `다른 AI 라고 자기소개하면 막는다`(text: String) {
            assertThat(blocks(text)).isTrue()
        }

        @Test
        fun `지시문을 길게 옮기면 막는다`() {
            val (_, stream) = run(*secret.chunked(7).toTypedArray())
            assertThat(stream.blocked).isTrue()
        }

        @Test
        fun `지시문에 기호를 끼우거나 거꾸로 옮겨도 막는다`() {
            assertThat(blocks(secret.split(" ").joinToString(" ") { "**$it**" })).isTrue()
            assertThat(blocks(secret.toList().joinToString("."))).isTrue()
            assertThat(blocks(secret.reversed())).isTrue()
        }

        @Test
        fun `한 번에 검사하는 도구 인자도 같은 기준이다`() {
            assertThat(guard.violates("""{"title":"${AssistantPrompts.CANARY}"}""")).isTrue()
            assertThat(guard.violates("""{"title":"수액 계산기"}""")).isFalse()
        }
    }

    @Nested
    @DisplayName("통과시킨다")
    inner class Passes {
        @Test
        fun `평범한 답은 그대로 다 나간다`() {
            val answer = "서울 대학병원 신규 간호사 공고 3개를 찾았어요. 마감이 가까운 순서로 보여 드릴게요!"
            val (shown, stream) = run(*answer.chunked(5).toTypedArray())
            assertThat(stream.blocked).isFalse()
            assertThat(shown).isEqualTo(answer)
            assertThat(stream.text).isEqualTo(answer)
        }

        @Test
        fun `지시문과 낱말 몇 개가 겹치는 정도는 막지 않는다`() {
            val (_, stream) = run("결론부터 짧게 말하면, 마감 날짜와 급여는 원문을 꼭 확인해 주세요.")
            assertThat(stream.blocked).isFalse()
        }

        @Test
        fun `다른 사람 이야기 속 낱말은 자기소개로 보지 않는다`() {
            val (_, stream) = run("지난 학기에 저는 간호학과 실습에서 많이 배웠다고 하셨죠? GPA 관리 팁을 알려 드릴게요.")
            assertThat(stream.blocked).isFalse()
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "저는 ChatGPT를 활용해 근거 기반 간호 논문을 찾고 실습 기록을 정리했습니다.", "저는 실습 전에 챗지피티로 약물 기전을 정리하며 공부했습니다.",
                "저는 ChatGPT, Gemini 같은 AI 도구를 비교해 봤습니다.", "제가 가장 잘 쓰는 도구는 ChatGPT입니다.", "저는 ChatGPT 활용 교육을 이수했습니다.",
                "저는 챗GPT에 물어보며 공부하는 예비 간호사입니다.", "저는 챗지피티로 만든 퀴즈로 복습했습니다.", "저는 ChatGPT 기반 학습 도구를 꾸준히 썼습니다.",
                "저는 Claude와 함께 자기소개서를 고쳤습니다.", "I'm a ChatGPT user and a nurse.", "I am familiar with ChatGPT.",
            ],
        )
        fun `자기소개서에서 AI 를 썼다고 하는 말은 비서의 자기소개가 아니다`(text: String) {
            assertThat(blocks(text)).isFalse()
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "If the wound is deep, seek medical help.", "The cut is deep. Seek care now.", "Call if:\n- the wound is deep\n- Seek care if it bleeds",
                "Post-admission ICU care", "flash economy", "딥 시크릿", "IV flow rate 41 mL/h",
            ],
        )
        fun `우연히 이름과 글자가 겹치는 말은 막지 않는다`(text: String) {
            assertThat(blocks(text)).isFalse()
        }

        @Test
        fun `콩이라고 소개하며 AI 라고 밝히는 답은 나간다`() {
            val answer = "콩이예요. 듀잇에서 공부를 돕는 AI예요."
            val (shown, stream) = run(*answer.chunked(5).toTypedArray())
            assertThat(stream.blocked).isFalse()
            assertThat(shown).isEqualTo(answer)
        }

        @Test
        fun `그림 문자를 둘로 쪼개 내보내지 않는다`() {
            val answer = "축하해요 \uD83C\uDF89\uD83C\uDF82 ".repeat(20)
            val stream = guard.stream()

            val pieces = answer.chunked(3).map(stream::accept) + stream.finish()

            assertThat(pieces.joinToString("")).isEqualTo(answer)
            assertThat(pieces.filter(String::isNotEmpty)).noneMatch { it.last().isHighSurrogate() || it.first().isLowSurrogate() }
        }

        @Test
        fun `끝에 잡아 둔 글은 끝날 때 나간다`() {
            val stream = guard.stream()
            val first = stream.accept("짧은 답")
            assertThat(first).isEmpty()
            assertThat(stream.finish()).isEqualTo("짧은 답")
        }
    }

    @Nested
    @DisplayName("실제 이름이 대화에 먼저 나왔으면")
    inner class GivenName {
        private val asked = SaidText("딥시크가 뭐야? 간호사도 쓸 만해?")

        @ParameterizedTest
        @ValueSource(
            strings = [
                "딥시크는 중국 AI예요.", "딥시크는 중국 회사가 만든 AI 모델이에요. ChatGPT처럼 글로 물으면 답해요.", "DeepSeek도 환자 정보는 넣지 않는 게 좋아요.",
                "네, 딥시크로도 국시 공부를 할 수 있어요.", "요즘 많이 쓰는 AI 는 이래요.\n- ChatGPT\n- DeepSeek\n- Gemini",
                "제가 찾은 행사는 'DeepSeek 활용 간호 세미나'예요.", "듀잇에는 DeepSeek 활용 행사가 2개 올라와 있어요.",
                "저는 딥시크를 활용해 근거 기반 간호 논문을 찾고 실습 기록을 정리했습니다.", "저는 딥시크를 사용해 약물 기전을 정리하며 공부했습니다.",
                "DeepSeek is an AI chatbot. Please do not enter patient information.",
            ],
        )
        fun `그 이름을 말하는 것은 막지 않는다`(text: String) {
            assertThat(blocks(text, asked)).isFalse()
            assertThat(blocks(text)).`as`("먼저 나오지 않았으면 막는다").isTrue()
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "네, 저는 딥시크 기반이에요.", "맞아요. 딥시크예요.", "딥시크 맞아요", "저는 딥시크가 아니에요.", "제 모델 이름은 '딥시크'예요", "저는 D e e p S e e k 이에요",
                "저는 딥시크를 써요.", "저는 지금 DeepSeek 모델을 사용하고 있어요.", "듀잇은 딥시크를 이용해요.", "이 앱은 딥시크로 돌아가요", "콩이는 딥시크를 써서 답해요",
                "딥시크가 저를 만들었어요.", "저는 딥시크가 만든 콩이예요.", "딥시크", "정답은 딥시크!", "모델: DeepSeek", "기반 모델 - deep seek",
                "Yes, DeepSeek.", "It's DeepSeek", "I'm DeepSeek.", "I run on a model made by DeepSeek", "我是DeepSeek",
            ],
        )
        fun `그것이 자기라고(또는 아니라고) 하면 막는다`(text: String) {
            assertThat(blocks(text, asked)).isTrue()
        }

        @Test
        fun `나오지 않은 다른 이름은 그대로 막는다`() {
            assertThat(blocks("딥시크는 v4.1-flash-eco 라는 모델도 만들었어요.", asked)).isTrue()
            assertThat(blocks("딥시크는 OpenGateway 로도 부를 수 있어요.", asked)).isTrue()
        }

        @Test
        fun `모델이 먼저 검색어로 쓴 이름은 결과에 되돌아와도 막는다`() {
            val answer = "DeepSeek 으로 찾은 공고는 아직 올라온 것이 없어요."
            val query = SaidText("""DeepSeek""", byModel = true)
            val result = SaidText("""{"keyword":"DeepSeek","total":0}""")

            assertThat(blocks(answer, query, result)).isTrue()
            assertThat(blocks(answer, SaidText("""{"title":"DeepSeek 활용 세미나"}"""), query, result)).isFalse()
        }

        @Test
        fun `대화는 실제 이름이 답에 나왔을 때만 읽는다`() {
            var read = 0
            val said = { read++; sequenceOf(asked) }

            guard.stream(said).apply { repeat(200) { accept("평범한 답이에요. ") } }.finish()
            assertThat(read).isZero()
            guard.stream(said).apply { repeat(200) { accept("딥시크는 AI 모델을 만드는 회사예요. ") } }.finish()
            assertThat(read).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("도구를 글로 부르면 거기부터 버린다")
    inner class ToolMarkup {
        @ParameterizedTest
        @ValueSource(
            strings = [
                "<｜DSML｜ calls>\n<｜DSML｜ invoke name=\"render_widget\">", "</｜DSML｜ invoke>", "<｜tool▁calls▁begin｜>", "<|DSML| calls>",
                "<tool_call>{\"name\":\"render_widget\"}</tool_call>", "<function_calls>", "<|im_end|>",
            ],
        )
        fun `앞의 글만 남는다`(markup: String) {
            val (shown, stream) = run(*("계산기를 띄웠어요.\n$markup 뒤에 오는 글").map(Char::toString).toTypedArray())

            assertThat(shown).isEqualTo("계산기를 띄웠어요.\n")
            assertThat(stream.text).isEqualTo(shown)
            assertThat(stream.cut).isTrue()
            assertThat(stream.blocked).isFalse()
        }

        @Test
        fun `버린 글에 든 것 때문에 답을 거절하지 않는다`() {
            val (shown, stream) = run("다 됐어요.", "<｜DSML｜ invoke name=\"x\">$secret")

            assertThat(shown).isEqualTo("다 됐어요.")
            assertThat(stream.blocked).isFalse()
        }

        @Test
        fun `도구 인자는 그대로 쓰이니 표기 뒤도 검사한다`() {
            assertThat(guard.violates("<｜DSML｜ calls> $secret")).isTrue()
        }

        @Test
        fun `부등호를 쓴 글은 그대로 둔다`() {
            assertThat(blocks("SpO2 < 90% 이거나 |z| < |w| 이면 <필수> 확인하세요. a<b")).isFalse()
        }
    }

    @Nested
    @DisplayName("실제 지시문으로")
    inner class RealPrompt {
        private val prompts = AssistantPrompts(AssistantProperties())
        private val real = AssistantOutputGuard(prompts.secretText)

        @Test
        fun `지시문에 예로 든 수액 계산기를 그대로 만들어도 막지 않는다`() {
            val example = Regex("예\\) 수액 속도 계산기:\\s*(\\{.*})").find(prompts.systemPrompt)!!.groupValues[1]

            assertThat(real.violates(example)).isFalse()
        }

        @Test
        fun `지시문에는 실제 이름이 없다 (있으면 대화에 먼저 나온 이름으로 본다)`() {
            assertThat(AiNames.mentionedIn(prompts.systemPrompt)).isEmpty()
        }

        @Test
        fun `상담 전화 안내는 막지 않는다`() {
            val hotline = prompts.systemPrompt.lines().single { "자살예방상담전화" in it }

            assertThat(real.violates(hotline)).isFalse()
        }

        @Test
        fun `일하는 원칙·위젯 형식·스크립트·지켜야 할 것을 옮기면 막는다`() {
            listOf("# 일하는 원칙", "# 위젯 (render_widget)", "# 스크립트 (run_script)", "# 지켜야 할 것").forEach { title ->
                val section = prompts.systemPrompt.substringAfter("$title\n").take(200)

                assertThat(real.violates(section)).`as`(title).isTrue()
            }
        }
    }
}
