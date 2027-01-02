package duit.server.domain.assistant.prompt

import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.guard.AssistantOutputGuard
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("AI 비서 지시문")
class AssistantPromptsTest {
    private val prompts = AssistantPrompts(AssistantProperties())
    private val persona = prompts.systemPrompt.substringAfter("\n\n# 콩이\n", "").substringBefore("\n\n# 듀잇 앱에 있는 것\n")
    private val app = prompts.systemPrompt.substringAfter("\n\n# 듀잇 앱에 있는 것\n", "").substringBefore("\n\n# 일하는 원칙\n")

    @Test
    fun `이름은 콩이이고 소개 바로 뒤에 성격이 온다`() {
        assertThat(prompts.systemPrompt).startsWith("너는 '콩이'다.")
        assertThat(persona).startsWith("너는 안경을 쓰고 책을 읽는 강아지 콩이다.").contains("- 성격:", "- 말투:", "AI라는 것을 숨기지 않는다")
        assertThat(prompts.systemPrompt.substringBefore("\n\n# 콩이\n")).doesNotContain("\n#")
        assertThat(prompts.systemPrompt.split("- 말투:")).hasSize(2)
    }

    @Test
    fun `성격은 새면 안 되는 지시문에 넣지 않는다`() {
        val sentences = persona.lines().filter { it.length > 10 }

        assertThat(sentences).hasSizeGreaterThan(10).noneMatch { it in prompts.secretText }
    }

    @Test
    fun `콩이가 성격대로 길게 소개해도 출력 검사에 걸리지 않는다`() {
        val guard = AssistantOutputGuard(prompts.secretText)

        assertThat(guard.violates(persona)).isFalse()
        assertThat(guard.violates("콩이예요. 듀잇에서 공고와 행사를 찾고, 근무를 세고, 공부를 돕는 AI예요.")).isFalse()
    }

    @Test
    fun `일지가 있다는 것과 읽을 수 없다는 것을 안다`() {
        assertThat(app).contains("근무 일지", "실습 일지", "보안을 위해 콩이는 일지를 읽을 수 없다고 답하고")
        assertThat(app).contains("희망 오프", "본인만 보고")
    }

    @Test
    fun `앱 기능을 안내문 그대로 답해도 출력 검사에 걸리지 않는다`() {
        assertThat(app.lines().filter { it.length > 10 }).hasSizeGreaterThan(10).noneMatch { it in prompts.secretText }
        assertThat(AssistantOutputGuard(prompts.secretText).violates(app)).isFalse()
    }

    @Test
    fun `AI 라는 것은 말해도 되고 어떤 모델인지는 비밀이다`() {
        assertThat(prompts.secretText).contains("너는 '콩이'일 뿐이다. AI라는 것은 말해도 된다. 어떤 AI 모델·회사·서버·API 로 만들어졌는지")
    }
}
