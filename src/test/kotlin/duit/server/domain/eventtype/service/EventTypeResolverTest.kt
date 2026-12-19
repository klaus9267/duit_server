package duit.server.domain.eventtype.service

import duit.server.support.fixture.EventTypeFixtures
import duit.server.support.fixture.EventTypeFixtures.INTERNSHIP
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("요청의 행사 유형 해석")
class EventTypeResolverTest {

    /** 관리자가 인턴십을 추가하고 공모전을 지운 목록 */
    private val snapshot = EventTypeSnapshot(EventTypeFixtures.builtIns().filter { it.code != "CONTEST" } + INTERNSHIP)
    private val resolver = EventTypeResolver(EventTypeFixtures.catalog(snapshot))

    @Nested
    @DisplayName("새 행사")
    inner class NewEvent {

        @Test
        fun `eventTypeCode 가 있으면 그것을 쓴다 (공백·소문자 정리)`() {
            assertThat(resolver.forNewEvent(" internship ", "TRAINING")).isEqualTo("INTERNSHIP")
        }

        @Test
        fun `옛 앱의 eventType 만 오면 그 유형이다`() {
            assertThat(resolver.forNewEvent(null, "SEMINAR")).isEqualTo("SEMINAR")
            assertThat(resolver.forNewEvent("", "seminar")).isEqualTo("SEMINAR")
        }

        @Test
        fun `옛 앱이 지워진 기본 유형을 보내면 막지 않고 기타로 받는다`() {
            assertThat(resolver.forNewEvent(null, "CONTEST")).isEqualTo("ETC")
        }

        @Test
        fun `없는 유형은 400 이다`() {
            assertThatThrownBy { resolver.forNewEvent("NOPE", null) }
                .isInstanceOf(IllegalArgumentException::class.java).hasMessageContaining("NOPE")
            assertThatThrownBy { resolver.forNewEvent("CONTEST", "CONFERENCE") }
                .isInstanceOf(IllegalArgumentException::class.java).hasMessageContaining("CONTEST")
            assertThatThrownBy { resolver.forNewEvent(null, "NOPE") }
                .isInstanceOf(IllegalArgumentException::class.java).hasMessageContaining("NOPE")
        }

        @Test
        fun `유형이 없으면 400 이다`() {
            assertThatThrownBy { resolver.forNewEvent(null, null) }
                .isInstanceOf(IllegalArgumentException::class.java).hasMessage(EventTypeResolver.REQUIRED_MESSAGE)
            assertThatThrownBy { resolver.forNewEvent(" ", "") }
                .isInstanceOf(IllegalArgumentException::class.java).hasMessage(EventTypeResolver.REQUIRED_MESSAGE)
        }
    }

    @Nested
    @DisplayName("행사 수정")
    inner class Update {

        @Test
        fun `옛 앱이 받은 대체 유형을 그대로 돌려보내면 지금 유형을 지킨다`() {
            assertThat(resolver.forUpdate("INTERNSHIP", null, "TRAINING")).isEqualTo("INTERNSHIP")
            assertThat(resolver.forUpdate("INTERNSHIP", null, "INTERNSHIP")).isEqualTo("INTERNSHIP")
        }

        @Test
        fun `대체 유형이 바뀌기 전 값이나 다른 기본 유형이 와도 새 유형 행사는 그대로다 (eventTypeCode 로만 바꾼다)`() {
            assertThat(resolver.forUpdate("INTERNSHIP", null, "EDUCATION")).isEqualTo("INTERNSHIP")
            assertThat(resolver.forUpdate("INTERNSHIP", null, "CONTEST")).isEqualTo("INTERNSHIP")
        }

        @Test
        fun `목록이 낡아 지금 유형을 몰라도 새 유형 행사는 그대로다`() {
            assertThat(resolver.forUpdate("JUST_CREATED", null, "TRAINING")).isEqualTo("JUST_CREATED")
        }

        @Test
        fun `기본 유형 행사는 옛 앱이 고른 유형으로 바꾼다`() {
            assertThat(resolver.forUpdate("SEMINAR", null, "TRAINING")).isEqualTo("TRAINING")
            assertThat(resolver.forUpdate("SEMINAR", null, "CONTEST")).isEqualTo("ETC")
        }

        @Test
        fun `옛 필드로 새 유형 코드를 보내면 그 유형으로 바꾼다`() {
            assertThat(resolver.forUpdate("TRAINING", null, "INTERNSHIP")).isEqualTo("INTERNSHIP")
        }

        @Test
        fun `eventTypeCode 가 오면 그대로 바꾼다`() {
            assertThat(resolver.forUpdate("INTERNSHIP", "TRAINING", "TRAINING")).isEqualTo("TRAINING")
            assertThat(resolver.forUpdate("TRAINING", "INTERNSHIP", null)).isEqualTo("INTERNSHIP")
        }

        @Test
        fun `목록에 아직 없는 지금 유형(다른 서버가 방금 만든 유형)도 같은 값이 오면 지킨다`() {
            assertThat(resolver.forUpdate("JUST_CREATED", null, "JUST_CREATED")).isEqualTo("JUST_CREATED")
        }
    }

    @Nested
    @DisplayName("구독")
    inner class Subscription {

        @Test
        fun `구독은 정확히 그 유형이어야 한다`() {
            assertThat(resolver.forSubscription("INTERNSHIP", null)).isEqualTo("INTERNSHIP")
            assertThat(resolver.forSubscription(null, "training")).isEqualTo("TRAINING")
            assertThatThrownBy { resolver.forSubscription(null, "CONTEST") }.isInstanceOf(IllegalArgumentException::class.java)
            assertThatThrownBy { resolver.forSubscription(null, null) }.isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Nested
    @DisplayName("목록 필터")
    inner class Filter {

        @Test
        fun `둘 다 없으면 거르지 않는다`() {
            assertThat(resolver.filter(null, null)).isNull()
            assertThat(resolver.filter(listOf(" "), emptyList())).isNull()
        }

        @Test
        fun `옛 앱의 연수 필터에는 연수로 보이는 인턴십도 나온다`() {
            assertThat(resolver.filter(listOf("TRAINING"), null)).containsExactly("INTERNSHIP", "TRAINING")
        }

        @Test
        fun `새 클라이언트의 코드는 정확히 그 유형만 고르고, 두 필터는 합친다`() {
            assertThat(resolver.filter(null, listOf("internship"))).containsExactly("INTERNSHIP")
            assertThat(resolver.filter(listOf("SEMINAR"), listOf("INTERNSHIP"))).containsExactly("INTERNSHIP", "SEMINAR")
        }

        @Test
        fun `모르는 코드만 고르면 맞는 행사가 없다 (오류가 아니다)`() {
            assertThat(resolver.filter(listOf("CONTEST"), null)).isEmpty()
            assertThat(resolver.filter(null, listOf("NOPE"))).isEmpty()
            assertThat(resolver.filter(listOf("CONTEST"), listOf("SEMINAR"))).containsExactly("SEMINAR")
        }
    }
}
