package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.dto.AssistantSuggestion
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.service.ConfirmPart
import duit.server.domain.assistant.service.NoticePart
import duit.server.domain.assistant.service.SuggestionsPart
import duit.server.domain.assistant.service.TextPart
import duit.server.domain.assistant.service.TurnPart
import duit.server.domain.assistant.service.WidgetPart
import duit.server.domain.assistant.tool.ConfirmAction
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** 스트림 이벤트 하나. [seq] 는 차례 안에서 1부터 늘어난다 */
data class TurnEvent(val seq: Long, val name: String, val data: JsonNode)

/** 차례 이벤트를 받는 쪽 (SSE 연결 하나) */
interface TurnSubscriber {
    /** 지금까지의 상태를 보내고 이어서 받을 준비를 한다. 채널 잠금 안에서 불린다 */
    fun open(snapshot: TurnEvent): Boolean

    /** @return 연결이 끊겼으면 false (채널이 구독을 뗀다) */
    fun send(event: TurnEvent): Boolean

    fun heartbeat(): Boolean

    fun complete()
}

/**
 * 도는 차례 하나의 화면 상태와 구독자. 상태(조각 목록)가 곧 저장할 parts_json 이라 스트림과 기록이 어긋나지 않는다.
 *
 * - 이벤트는 차례를 돌리는 스레드 하나만 만든다. 구독자 쓰기는 채널 잠금 밖에서 한다 (느린 연결이 상태 갱신을 막지 않게).
 * - 다시 붙은 구독자는 snapshot(지금까지의 조각) 을 먼저 받고 그 뒤 이벤트를 받는다. 끊긴 동안 놓친 것이 없다.
 * - 구독자가 모두 떠나도 차례는 끝까지 돈다 (답은 저장되고 기록에서 보인다).
 */
class TurnChannel(
    val turnId: Long,
    val userId: Long,
    val clientMessageId: String,
    val createdAt: LocalDateTime,
    /** 차례 잠금 토큰 (하트비트가 잠금을 늦춘다) */
    val runToken: String,
    private val mapper: ObjectMapper,
) {
    private val lock = ReentrantLock()
    private val slots = ArrayList<Slot>()
    private val subscribers = ArrayList<TurnSubscriber>()
    private var seq = 0L
    private var openTextSlot: Int = -1
    private var statusText: String? = null
    private var terminal: TurnEvent? = null

    val startedAtNanos: Long = System.nanoTime()

    /** 사용자가 멈춰 달라고 했다 */
    val cancelRequested = AtomicBoolean(false)

    @Volatile
    var finishedStatus: AssistantTurnStatus? = null
        private set

    @Volatile
    var finishedAtNanos: Long = 0
        private set

    val isFinished: Boolean get() = finishedStatus != null

    fun turnEvent(): ObjectNode = mapper.createObjectNode()
        .put("turnId", turnId)
        .put("clientMessageId", clientMessageId)
        .put("createdAt", createdAt.toString())

    fun status(text: String) {
        val changed = lock.withLock { (statusText != text).also { statusText = text } }
        if (changed) emit("status", mapper.createObjectNode().put("text", text))
    }

    /** 모델 답 글을 이어 붙인다. 위젯 뒤에 오는 글은 새 조각이 된다 */
    fun appendText(delta: String) {
        if (delta.isEmpty()) return
        emit("text_delta") {
            if (openTextSlot < 0) {
                slots.add(Slot.Text(StringBuilder()))
                openTextSlot = slots.lastIndex
            }
            (slots[openTextSlot] as Slot.Text).builder.append(delta)
            mapper.createObjectNode().put("part", openTextSlot).put("text", delta)
        }
    }

    /** 지금 쓰고 있는 글 조각을 통째로 바꾼다 (출력 검사가 막았거나 다듬었다) */
    fun replaceOpenText(text: String) {
        emit("text_replace") {
            if (openTextSlot < 0) {
                slots.add(Slot.Text(StringBuilder()))
                openTextSlot = slots.lastIndex
            }
            val builder = (slots[openTextSlot] as Slot.Text).builder
            builder.setLength(0)
            builder.append(text)
            mapper.createObjectNode().put("part", openTextSlot).put("text", text)
        }
    }

    /** 지금 글 조각의 내용 (없으면 빈 글) */
    fun openText(): String = lock.withLock { if (openTextSlot < 0) "" else (slots[openTextSlot] as Slot.Text).builder.toString() }

    /** 다음 글은 새 조각으로 쓴다 (모델 호출이 바뀌었다) */
    fun closeText() {
        lock.withLock { openTextSlot = -1 }
    }

    /** 저장된 조각으로 채운다 (이 서버에 없는 끝난 차례에 다시 붙을 때). 구독자가 붙기 전에만 부른다 */
    fun restore(parts: List<TurnPart>) {
        lock.withLock {
            parts.forEach { part ->
                slots.add(if (part is TextPart) Slot.Text(StringBuilder(part.text)) else Slot.Fixed(part))
            }
            openTextSlot = -1
        }
    }

    fun addWidget(widget: ObjectNode, fallbackText: String) = addPart("widget", WidgetPart(widget, fallbackText))

    fun addConfirm(text: String, actions: List<ConfirmAction>, cancel: ConfirmAction? = null) = addPart("confirm", ConfirmPart(text, actions, cancel))

    fun addNotice(level: String, code: String, text: String) = addPart("notice", NoticePart(level, code, text))

    fun addSuggestions(items: List<AssistantSuggestion>) = addPart("suggestions", SuggestionsPart(items))

    /** 사용자에게 무언가 보였다 (글·위젯·확인 버튼). 안내와 이어서 물을 말만 있으면 보인 것이 아니다 */
    fun hasVisibleOutput(): Boolean = lock.withLock {
        slots.any { slot ->
            when (slot) {
                is Slot.Text -> slot.builder.isNotBlank()
                is Slot.Fixed -> slot.part !is NoticePart && slot.part !is SuggestionsPart
            }
        }
    }

    /** 저장할 조각 (빈 글은 뺀다) */
    fun parts(): List<TurnPart> = lock.withLock { materialize() }

    /** 차례가 끝났다. 마지막 이벤트(done 또는 error)를 보내고 구독자를 닫는다 */
    fun finish(status: AssistantTurnStatus, name: String, data: ObjectNode) {
        val targets = lock.withLock {
            if (terminal != null) return
            finishedStatus = status
            finishedAtNanos = System.nanoTime()
            val event = TurnEvent(++seq, name, data)
            terminal = event
            subscribers.toList().also { subscribers.clear() }
        }
        val event = terminal!!
        targets.forEach {
            it.send(event)
            it.complete()
        }
    }

    /**
     * 구독한다. 지금까지의 조각을 snapshot 으로 먼저 보내고, 끝난 차례면 마지막 이벤트까지 보내고 닫는다.
     * 구독은 [MAX_SUBSCRIBERS] 개까지다. 차례를 돌리는 스레드가 구독자마다 차례로 쓰니, 읽지 않는 연결이 쌓이면 답이 멈춘다. 넘으면 가장 오래된 것을 닫는다.
     * @return 구독했으면 true (이미 끊긴 연결이면 false)
     */
    fun subscribe(subscriber: TurnSubscriber): Boolean {
        val evicted = mutableListOf<TurnSubscriber>()
        lock.withLock {
            val snapshot = TurnEvent(seq, "snapshot", snapshotData())
            if (!subscriber.open(snapshot)) return false
            val last = terminal
            if (last != null) {
                subscriber.send(last)
                subscriber.complete()
            } else {
                subscribers.add(subscriber)
                while (subscribers.size > MAX_SUBSCRIBERS) evicted += subscribers.removeAt(0)
            }
        }
        evicted.forEach { it.complete() }
        return true
    }

    fun unsubscribe(subscriber: TurnSubscriber) {
        lock.withLock { subscribers.remove(subscriber) }
    }

    fun subscriberCount(): Int = lock.withLock { subscribers.size }

    /** 연결이 끊기지 않게 주석을 보낸다 (프록시 유휴 시간 대비) */
    fun heartbeat() {
        val targets = lock.withLock { subscribers.toList() }
        targets.filterNot { it.heartbeat() }.forEach(::unsubscribe)
    }

    private fun addPart(name: String, part: TurnPart) {
        emit(name) {
            openTextSlot = -1
            slots.add(Slot.Fixed(part))
            part.toJson(mapper).put("part", slots.lastIndex)
        }
    }

    private fun emit(name: String, data: ObjectNode) = emit(name) { data }

    private fun emit(name: String, mutate: () -> ObjectNode) {
        val (event, targets) = lock.withLock {
            if (terminal != null) return
            val data = mutate()
            TurnEvent(++seq, name, data) to subscribers.toList()
        }
        targets.filterNot { it.send(event) }.forEach(::unsubscribe)
    }

    private fun snapshotData(): ObjectNode = mapper.createObjectNode().apply {
        put("turnId", turnId)
        put("clientMessageId", clientMessageId)
        put("createdAt", createdAt.toString())
        put("status", (finishedStatus ?: AssistantTurnStatus.RUNNING).name)
        statusText?.let { put("statusText", it) }
        // 스트림 조각 번호를 그대로 쓴다 (빈 글 조각도 자리를 지킨다)
        putArray("parts").apply {
            slots.forEachIndexed { index, slot ->
                when (slot) {
                    is Slot.Text -> addObject().put("type", "text").put("text", slot.builder.toString()).put("part", index)
                    is Slot.Fixed -> add(slot.part.toJson(mapper).put("part", index))
                }
            }
        }
    }

    private fun materialize(): List<TurnPart> = slots.mapNotNull { slot ->
        when (slot) {
            is Slot.Text -> slot.builder.toString().takeIf(String::isNotBlank)?.let(::TextPart)
            is Slot.Fixed -> slot.part
        }
    }

    private sealed interface Slot {
        class Text(val builder: StringBuilder) : Slot
        class Fixed(val part: TurnPart) : Slot
    }

    companion object {
        const val MAX_SUBSCRIBERS = 6
    }
}
