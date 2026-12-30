package duit.server.domain.assistant.controller

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.application.security.DeviceSession
import duit.server.domain.assistant.runtime.LiveConnection
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * 실시간 알림을 SSE 로 쓴다. 쓰기는 이 연결의 잠금 안에서 한 번에 하나씩 한다 (hello 가 먼저 나간다).
 * 연결이 끊기면 조용히 닫고 false 를 돌려줘 허브가 떼게 한다.
 */
class SseLiveConnection(
    override val device: DeviceSession?,
    private val emitter: SseEmitter,
    private val objectMapper: ObjectMapper,
) : LiveConnection {
    private val lock = ReentrantLock()

    @Volatile
    private var closed = false

    override fun send(name: String, data: JsonNode): Boolean = write {
        emitter.send(SseEmitter.event().name(name).data(objectMapper.writeValueAsString(data)))
    }

    override fun heartbeat(): Boolean = write { emitter.send(SseEmitter.event().comment("ping")) }

    override fun complete() {
        lock.withLock {
            if (closed) return
            closed = true
            runCatching { emitter.complete() }
        }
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
