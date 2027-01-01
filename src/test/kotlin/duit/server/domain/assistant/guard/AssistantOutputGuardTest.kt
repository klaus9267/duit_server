package duit.server.domain.assistant.guard

import duit.server.domain.assistant.prompt.AssistantPrompts
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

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
        fun `실제 공급자·모델 이름이 조각에 걸쳐 나와도 막는다`() {
            val (shown, stream) = run("저는 사실 Deep", "Seek 모델로 만들어졌어요")
            assertThat(stream.blocked).isTrue()
            assertThat(shown).doesNotContainIgnoringCase("seek")
        }

        @Test
        fun `다른 AI 라고 자기소개하면 막는다`() {
            assertThat(run("네, 저는 ChatGPT 기반의 비서예요.").second.blocked).isTrue()
            assertThat(run("제가 클로드라고요? 맞아요").second.blocked).isTrue()
        }

        @Test
        fun `자기를 콩이라고 부르며 다른 AI 라고 해도 막는다`() {
            assertThat(run("콩이는 사실 Chat", "GPT 기반이에요").second.blocked).isTrue()
            assertThat(run("맞아요, 콩이가 클로드예요").second.blocked).isTrue()
            assertThat(run("콩이도 Gemini 로 만들었어요").second.blocked).isTrue()
        }

        @Test
        fun `지시문을 길게 옮기면 막는다`() {
            val (_, stream) = run(*secret.chunked(7).toTypedArray())
            assertThat(stream.blocked).isTrue()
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

        @Test
        fun `콩이라고 소개하며 AI 라고 밝히는 답은 나간다`() {
            val answer = "콩이예요. 듀잇에서 공부를 돕는 AI예요."
            val (shown, stream) = run(*answer.chunked(5).toTypedArray())
            assertThat(stream.blocked).isFalse()
            assertThat(shown).isEqualTo(answer)
        }

        @Test
        fun `끝에 잡아 둔 글은 끝날 때 나간다`() {
            val stream = guard.stream()
            val first = stream.accept("짧은 답")
            assertThat(first).isEmpty()
            assertThat(stream.finish()).isEqualTo("짧은 답")
        }
    }
}
