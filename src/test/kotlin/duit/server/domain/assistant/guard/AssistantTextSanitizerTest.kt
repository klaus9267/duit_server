package duit.server.domain.assistant.guard

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.TimeUnit

@DisplayName("AI 비서 답 글 다듬기")
class AssistantTextSanitizerTest {

    @Test
    fun `마크다운 이미지는 대체 글만 남긴다 (주소로 정보가 새는 길을 막는다)`() {
        val text = "결과예요 ![요약](https://evil.example/collect?q=user-secret) 끝"
        assertThat(AssistantTextSanitizer.clean(text)).isEqualTo("결과예요 요약 끝")
    }

    @Test
    fun `외부 링크는 글자만 남긴다`() {
        assertThat(AssistantTextSanitizer.clean("[지원하기](https://evil.example/apply) 버튼을 눌러요"))
            .isEqualTo("지원하기 버튼을 눌러요")
        assertThat(AssistantTextSanitizer.clean("[여기](javascript:alert(1))")).isEqualTo("여기")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "[여기](//evil.example/a)", "[여기](evil.example/a)", "[여기](www.evil.example)", "[여기](<https://evil.example/a b>)", "[여기](https&colon;//evil.example)",
            "[여기](\nhttps://evil.example\n)", "[여기](https://evil.example \"제목\")", "[여기](https://evil.example\n\"제목\")", "[여기](https://evil.example/a_(b)_(c))",
            "![여기](https://evil.example/a.png)", "![여기](//evil.example/a.png)", "[![여기](https://evil.example/a.png)](https://evil.example)",
            "[여<!-- -->기](https://evil.example)", "[여기](https://evil.example/?q=사용자 이름)", "[여기](job:12)",
        ],
    )
    fun `주소를 어떻게 적어도 글자만 남는다`(text: String) {
        assertThat(AssistantTextSanitizer.clean(text)).isEqualTo("여기")
    }

    @Test
    fun `대괄호가 든 글자와 여러 줄에 걸친 이미지도 지운다`() {
        assertThat(AssistantTextSanitizer.clean("![표 [1]](https://evil.example/a.png)")).isEqualTo("표 [1]")
        assertThat(AssistantTextSanitizer.clean("![첫 줄\n둘째 줄](https://evil.example/a.png)")).isEqualTo("첫 줄\n둘째 줄")
    }

    @Test
    fun `HTML 태그와 참조 링크 정의를 지운다`() {
        val text = "<img src=x onerror=alert(1)>안녕하세요 <b>굵게</b>\n[1]: https://evil.example\n끝"
        assertThat(AssistantTextSanitizer.clean(text)).isEqualTo("안녕하세요 굵게\n\n끝")
    }

    @Test
    fun `긴 속성을 단 태그와 겹쳐 쓴 태그도 지운다`() {
        assertThat(AssistantTextSanitizer.clean("앞<img src=\"https://evil.example/?q=${"x".repeat(3_000)}\">뒤")).isEqualTo("앞뒤")
        assertThat(AssistantTextSanitizer.clean("앞<img/src=https://evil.example/a.png>뒤")).isEqualTo("앞뒤")
        assertThat(AssistantTextSanitizer.clean("앞<<b>img src=https://evil.example/a.png>뒤")).isEqualTo("앞뒤")
        assertThat(AssistantTextSanitizer.clean("자세히 <https://evil.example/a>")).isEqualTo("자세히 https://evil.example/a")
    }

    @Test
    fun `인용과 목록 안의 참조 링크 정의도 지운다`() {
        assertThat(AssistantTextSanitizer.clean("가\n> [1]: https://evil.example\n- [2]: <https://evil.example> \"제목\"\n나")).isEqualTo("가\n\n나")
    }

    @ParameterizedTest
    @CsvSource(
        "[공지](중요) 마감이 바뀌었어요",
        "[주입 속도](125mL/h)",
        "[주의]: 투약 전에 확인하세요",
        "[참고]: 3교대예요",
        "배열 a[0](첫째)",
    )
    fun `주소가 아닌 괄호와 대괄호는 답의 내용이라 남긴다`(text: String) {
        assertThat(AssistantTextSanitizer.clean(text)).isEqualTo(text)
    }

    @Test
    fun `간단한 마크다운과 부등호는 그대로 둔다`() {
        val text = "**마감 임박** 공고예요\n- 경력 < 1년\n- 연봉 3,600만원 이상"
        assertThat(AssistantTextSanitizer.clean(text)).isEqualTo(text)
    }

    @ParameterizedTest
    @ValueSource(ints = [1_900, 50_000])
    fun `아주 긴 주소에도 스택이 넘치지 않는다`(length: Int) {
        val path = "x".repeat(length)
        assertThat(AssistantTextSanitizer.clean("[지원](https://evil.example/$path)")).isEqualTo("지원")
        assertThat(AssistantTextSanitizer.clean("![그림](https://evil.example/$path)")).isEqualTo("그림")
        assertThat(AssistantTextSanitizer.clean("[지원](https://evil.example/$path")).isEqualTo("[지원](https://evil.example/$path")
    }

    @ParameterizedTest
    @ValueSource(strings = ["[", "![", "[a](", "[a](b:", "[a](b:((", "<a ", "<!--", "[a]: ", "> [1]: x\n", "<a@", "![[a]", "[a](b:c)\n\"", "((((", "]]]]"])
    @Timeout(value = 5, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun `같은 모양을 수없이 되풀이해도 금방 끝난다`(piece: String) {
        assertThat(AssistantTextSanitizer.clean(piece.repeat(20_000)).length).isLessThanOrEqualTo(piece.length * 20_000)
    }
}
