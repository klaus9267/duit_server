package duit.server.domain.subscription.service.matcher

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("KeywordMatcher - 구독 키워드 매칭 규칙")
class KeywordMatcherTest {

    @ParameterizedTest(name = "[{index}] ''{0}'' 는 ''{1}'' 에 걸린다")
    @CsvSource(
        "중환자실, 중환자 실 간호사 모집",
        "중환자 실, 중환자실 간호사 모집",
        "ICU, 내과 icu 전담 간호사",
        "ＩＣＵ, 내과 ICU 전담 간호사",
        "'(주)한빛', 주식회사 한빛 주한빛 간호사",
        "신규 간호사, 2026년 간호사(신규) 채용",
        "간호사 서울, 서울 지역 간호사",
    )
    fun matches(keyword: String, title: String) {
        assertThat(KeywordMatcher.matches(keyword, listOf(title))).isTrue()
    }

    @ParameterizedTest(name = "[{index}] ''{0}'' 는 ''{1}'' 에 걸리지 않는다")
    @CsvSource(
        "부산 간호사, 서울 간호사 채용",
        "응급실, 중환자실 간호사",
        "'!!!', 아무 공고",
    )
    fun doesNotMatch(keyword: String, title: String) {
        assertThat(KeywordMatcher.matches(keyword, listOf(title))).isFalse()
    }

    @Test
    fun `단어는 서로 다른 필드에 있어도 되지만, 한 단어가 필드 경계를 넘어 이어 붙지는 않는다`() {
        val fields = listOf("병동 간호사 채용", "서울특별시 강남구")

        assertThat(KeywordMatcher.matches("서울 간호사", fields)).isTrue()
        // "채용" + "서울" 이 이어 붙어 "채용서울" 로 걸리면 안 된다
        assertThat(KeywordMatcher.matches("채용서울", fields)).isFalse()
    }

    @Test
    fun `저장 형태는 앞뒤 공백을 지우고 연속 공백을 하나로 줄인다`() {
        assertThat(KeywordMatcher.clean("  서울\t 간호사 \n")).isEqualTo("서울 간호사")
    }

    @Test
    fun `같은 단어 묶음이면 순서·띄어쓰기·대소문자가 달라도 같은 키워드다`() {
        assertThat(KeywordMatcher.identity("Seoul  간호사")).isEqualTo(KeywordMatcher.identity("간호사 seoul"))
        assertThat(KeywordMatcher.identity("중환자실")).isNotEqualTo(KeywordMatcher.identity("중환자 실"))
        assertThat(KeywordMatcher.identity("?! ~")).isEmpty()
    }
}
