package duit.server.domain.assistant.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import duit.server.domain.assistant.runtime.TurnEvent
import duit.server.domain.assistant.runtime.TurnSubscriber
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 차례 이벤트를 SSE 로 쓴다. 쓰기는 이 연결의 잠금 안에서 한 번에 하나씩 한다 (snapshot 이 늘 먼저 나간다).
 * 연결이 끊기면 조용히 닫고 false 를 돌려줘 채널이 구독을 떼게 한다 — 차례는 계속 돈다.
 */
class SseTurnSubscriber(
    private val emitter: SseEmitter,
    private val objectMapper: ObjectMapper,
) : TurnSubscriber {
    private val lock = ReentrantLock()

    @Volatile
    private var closed = false

    override fun open(snapshot: TurnEvent): Boolean = send(snapshot)

    override fun send(event: TurnEvent): Boolean = write {
        emitter.send(SseEmitter.event().id(event.seq.toString()).name(event.name).data(objectMapper.writeValueAsString(event.data)))
    }

    override fun heartbeat(): Boolean = write { emitter.send(SseEmitter.event().comment("ping")) }

    override fun complete() {
        lock.withLock {
            if (closed) return
            closed = true
            runCatching { emitter.complete() }
        }
    }

    /** 차례를 시작하지 못했다: error 이벤트 하나를 보내고 닫는다 */
    fun fail(error: ObjectNode) {
        write { emitter.send(SseEmitter.event().name("error").data(objectMapper.writeValueAsString(error))) }
        complete()
    }

    /** 연결이 끝났다 (시간 초과·클라이언트 종료). 더 쓰지 않는다 */
    fun markClosed() {
        closed = true
    }

    private inline fun write(block: () -> Unit): Boolean = lock.withLock {
        if (closed) return false
        try {
            block()
            true
        } catch (e: Exception) {
            // 클라이언트가 떠났거나 이미 끝난 연결
            closed = true
            runCatching { emitter.complete() }
            false
        }
    }
}
