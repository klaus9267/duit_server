package duit.server.domain.assistant

import duit.server.domain.assistant.dto.AssistantScreenContext
import duit.server.domain.assistant.service.AssistantSuggestions
import duit.server.domain.duty.service.DutySpaceRole
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("AI 비서 추천 문구")
class AssistantSuggestionsTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        "NURSE, 나이트 횟수|수액 계산기|행사 찾기|O/X 퀴즈",
        "STUDENT, 신규 간호사 공고|행사 찾기|수액 계산기|국시 퀴즈",
        "WAITING, 발령 전 교육|행사 찾기|수액 계산기|O/X 퀴즈",
    )
    fun `근무 공간에서 고른 것에 맞춰 네 개를 준다`(role: DutySpaceRole, expected: String) {
        assertThat(labels(role = role)).isEqualTo(expected.split("|"))
        assertThat(labels(role = role, hasMemories = true)).isEqualTo(expected.split("|"))
    }

    @Test
    fun `근무 공간이 없는 앱에는 근무 이야기를 꺼내지 않고, 기억이 있으면 내 조건부터 보여 준다`() {
        val general = listOf("신규 간호사 공고", "이번 달 행사", "수액 계산기", "국시 퀴즈")

        assertThat(labels(role = null)).isEqualTo(general)
        assertThat(labels(role = null, hasMemories = true)).isEqualTo(listOf("내 조건 공고") + general)
    }

    @Test
    fun `보던 화면에 맞는 것이 먼저 오고 여섯 개를 넘지 않는다`() {
        val job = AssistantScreenContext.of("JOB_DETAIL", "job:1")
        val bookmarks = AssistantScreenContext.of("BOOKMARKS", null)

        assertThat(labels(job, DutySpaceRole.NURSE)).containsExactly("핵심만 정리", "비슷한 공고", "병원 정보", "지원 준비", "나이트 횟수", "수액 계산기")
        assertThat(labels(bookmarks, DutySpaceRole.STUDENT)).startsWith("마감 임박 정리", "지난 항목 정리", "신규 간호사 공고").hasSize(6)
    }

    private fun labels(screen: AssistantScreenContext? = null, role: DutySpaceRole?, hasMemories: Boolean = false): List<String> =
        AssistantSuggestions.of(screen, hasMemories, role).map { it.label }
}
