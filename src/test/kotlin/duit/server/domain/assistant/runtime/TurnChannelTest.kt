package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.service.NoticePart
import duit.server.domain.assistant.service.TextPart
import duit.server.domain.assistant.service.WidgetPart
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("AI 비서 차례 채널")
class TurnChannelTest {
    private val mapper = ObjectMapper()

    private class Recorder : TurnSubscriber {
        val events = mutableListOf<TurnEvent>()
        var completed = false
        var alive = true

        override fun open(snapshot: TurnEvent): Boolean = alive.also { if (it) events.add(snapshot) }
        override fun send(event: TurnEvent): Boolean = alive.also { if (it) events.add(event) }
        override fun heartbeat(): Boolean = alive
        override fun complete() {
            completed = true
        }
    }

    private fun channel() = TurnChannel(1L, 7L, "m-1", LocalDateTime.of(2026, 12, 20, 9, 0), "token", mapper)

    @Test
    fun `글 조각은 이어 붙고 위젯 뒤의 글은 새 조각이 된다`() {
        val channel = channel()
        channel.appendText("안녕")
        channel.appendText("하세요")
        channel.addWidget(mapper.createObjectNode().put("v", 1), "위젯 요약")
        channel.appendText("다음 글")

        val parts = channel.parts()
        assertThat(parts).hasSize(3)
        assertThat((parts[0] as TextPart).text).isEqualTo("안녕하세요")
        assertThat(parts[1]).isInstanceOf(WidgetPart::class.java)
        assertThat((parts[2] as TextPart).text).isEqualTo("다음 글")
        assertThat(channel.hasVisibleOutput()).isTrue()
    }

    @Test
    fun `안내만 있으면 보인 것이 아니다`() {
        val channel = channel()
        channel.addNotice("error", "ASSISTANT_FAILED", "실패")
        assertThat(channel.hasVisibleOutput()).isFalse()
        assertThat(channel.parts().single()).isInstanceOf(NoticePart::class.java)
    }

    @Test
    fun `늦게 붙은 구독자는 지금까지의 조각을 snapshot 으로 먼저 받고 이어서 받는다`() {
        val channel = channel()
        channel.status("생각하고 있어요")
        channel.appendText("앞부분")

        val late = Recorder()
        channel.subscribe(late)
        channel.appendText(" 뒷부분")
        channel.finish(AssistantTurnStatus.COMPLETED, "done", mapper.createObjectNode().put("status", "COMPLETED"))

        assertThat(late.events.map { it.name }).containsExactly("snapshot", "text_delta", "done")
        val snapshot = late.events.first().data
        assertThat(snapshot.path("statusText").asText()).isEqualTo("생각하고 있어요")
        assertThat(snapshot.path("parts")[0].path("text").asText()).isEqualTo("앞부분")
        assertThat(late.events[1].data.path("text").asText()).isEqualTo(" 뒷부분")
        assertThat(late.events.map { it.seq }).isSorted()
        assertThat(late.completed).isTrue()
    }

    @Test
    fun `끝난 차례에 붙으면 snapshot 과 마지막 이벤트를 받고 닫힌다`() {
        val channel = channel()
        channel.appendText("답")
        channel.finish(AssistantTurnStatus.COMPLETED, "done", mapper.createObjectNode().put("status", "COMPLETED"))

        val recorder = Recorder()
        channel.subscribe(recorder)

        assertThat(recorder.events.map { it.name }).containsExactly("snapshot", "done")
        assertThat(recorder.completed).isTrue()
        assertThat(channel.subscriberCount()).isZero()
    }

    @Test
    fun `끊긴 구독자는 떼고 차례는 계속 간다`() {
        val channel = channel()
        val gone = Recorder()
        channel.subscribe(gone)
        gone.alive = false

        channel.appendText("계속")

        assertThat(channel.subscriberCount()).isZero()
        assertThat((channel.parts().single() as TextPart).text).isEqualTo("계속")
    }

    @Test
    fun `글을 통째로 바꾸면 text_replace 가 나가고 저장할 글도 바뀐다`() {
        val channel = channel()
        val recorder = Recorder()
        channel.subscribe(recorder)
        channel.appendText("새면 안 되는 글")
        channel.replaceOpenText("그건 알려 드릴 수 없어요.")

        assertThat(recorder.events.last().name).isEqualTo("text_replace")
        assertThat((channel.parts().single() as TextPart).text).isEqualTo("그건 알려 드릴 수 없어요.")
    }

    @Test
    fun `끝난 뒤에는 이벤트를 더 내지 않는다`() {
        val channel = channel()
        channel.finish(AssistantTurnStatus.CANCELLED, "done", mapper.createObjectNode())
        channel.appendText("늦은 글")
        assertThat(channel.parts()).isEmpty()
        assertThat(channel.finishedStatus).isEqualTo(AssistantTurnStatus.CANCELLED)
    }

    @Test
    fun `구독이 너무 많으면 가장 오래된 것부터 닫는다 (읽지 않는 연결이 답을 막지 못하게)`() {
        val channel = channel()
        val recorders = List(TurnChannel.MAX_SUBSCRIBERS + 2) { Recorder().also(channel::subscribe) }

        channel.appendText("안녕")

        assertThat(channel.subscriberCount()).isEqualTo(TurnChannel.MAX_SUBSCRIBERS)
        assertThat(recorders.map { it.completed }).startsWith(true, true).endsWith(false).filteredOn { it }.hasSize(2)
        assertThat(recorders.take(2)).allSatisfy { assertThat(it.events.map(TurnEvent::name)).containsExactly("snapshot") }
        assertThat(recorders.drop(2)).allSatisfy { assertThat(it.events.map(TurnEvent::name)).containsExactly("snapshot", "text_delta") }
    }
}
