package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.JsonNode
import duit.server.domain.assistant.config.AssistantProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** 대화 화면을 연 기기 하나의 실시간 연결 (SSE 하나) */
interface LiveConnection {
    /** @return 연결이 끊겼으면 false (허브가 뗀다) */
    fun send(name: String, data: JsonNode): Boolean

    fun heartbeat(): Boolean

    fun complete()
}

/**
 * 사용자별 실시간 연결 (대화 화면을 연 기기들). 한 기기에서 묻거나 위젯에 값을 넣으면 다른 기기에 바로 알린다.
 *
 * - 이 서버에 붙은 연결만 안다. 배포로 서버가 바뀌면 연결이 끊기고, 앱은 다시 붙어 기록을 다시 읽는다 (놓친 것이 없다).
 * - 사용자당 [AssistantProperties.Run.maxLiveConnectionsPerUser] 개까지. 넘으면 가장 오래된 연결을 닫는다.
 * - 하트비트마다 주석을 보내 프록시가 끊지 않게 하고, 끊긴 연결을 치운다.
 * - 알림은 보내기만 한다: 받는 쪽이 놓쳐도 기록 API 가 진실이다.
 */
@Component
class AssistantLiveHub(private val properties: AssistantProperties) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val connections = ConcurrentHashMap<Long, CopyOnWriteArrayList<LiveConnection>>()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "assistant-live").apply { isDaemon = true }
    }

    init {
        val interval = properties.run.heartbeatInterval.toMillis().coerceAtLeast(1_000)
        scheduler.scheduleWithFixedDelay(::tick, interval, interval, TimeUnit.MILLISECONDS)
    }

    fun connect(userId: Long, connection: LiveConnection) {
        val evicted = mutableListOf<LiveConnection>()
        connections.compute(userId) { _, current ->
            val list = current ?: CopyOnWriteArrayList()
            list.add(connection)
            while (list.size > properties.run.maxLiveConnectionsPerUser.coerceAtLeast(1)) evicted += list.removeAt(0)
            list
        }
        evicted.forEach { runCatching { it.complete() } }
    }

    fun disconnect(userId: Long, connection: LiveConnection) {
        connections.computeIfPresent(userId) { _, list ->
            list.remove(connection)
            list.takeUnless { it.isEmpty() }
        }
    }

    /** 이 사용자의 연결 모두에 알린다 */
    fun publish(userId: Long, name: String, data: JsonNode) {
        connections[userId]?.forEach { connection ->
            if (!connection.send(name, data)) disconnect(userId, connection)
        }
    }

    fun connectionCount(userId: Long): Int = connections[userId]?.size ?: 0

    private fun tick() {
        connections.forEach { (userId, list) ->
            list.forEach { connection ->
                try {
                    if (!connection.heartbeat()) disconnect(userId, connection)
                } catch (e: Exception) {
                    log.warn("AI 비서 실시간 연결 하트비트 실패: user={}", userId, e)
                    disconnect(userId, connection)
                }
            }
        }
    }

    /** 서버가 내려간다: 연결을 닫아 앱이 바로 다른 서버에 다시 붙게 한다 */
    override fun destroy() {
        scheduler.shutdownNow()
        connections.values.flatten().forEach { runCatching { it.complete() } }
        connections.clear()
    }
}
