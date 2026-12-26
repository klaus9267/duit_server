package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import duit.server.application.security.DeviceSession
import duit.server.application.security.SignedOutDevices
import duit.server.domain.assistant.config.AssistantProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.context.event.ContextClosedEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** 대화 화면을 연 기기 하나의 실시간 연결 (SSE 하나) */
interface LiveConnection {
    /** 연결한 기기. 기기 정보를 보내지 않는 앱이면 null */
    val device: DeviceSession?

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
 * - 연결해 둔 사이에 로그아웃한 기기에는 더 보내지 않고 닫는다.
 * - 알림은 보내기만 한다: 받는 쪽이 놓쳐도 기록 API 가 진실이다.
 */
@Component
class AssistantLiveHub(
    private val properties: AssistantProperties,
    private val signedOutDevices: SignedOutDevices,
) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val connections = ConcurrentHashMap<Long, CopyOnWriteArrayList<LiveConnection>>()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "assistant-live").apply { isDaemon = true }
    }

    @Volatile
    private var closing = false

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
        // 닫는 사이에 붙은 연결도 남기지 않는다
        if (closing) closeAll()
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
            if (closedBySignOut(connection) || !connection.send(name, data)) disconnect(userId, connection)
        }
    }

    /** 저장된 대화가 바뀌었다 (지웠거나 끝난 답을 고쳤다). 앱은 기록을 처음부터 다시 읽는다 */
    fun publishHistoryChanged(userId: Long) = publish(userId, "history_changed", JsonNodeFactory.instance.objectNode())

    fun connectionCount(userId: Long): Int = connections[userId]?.size ?: 0

    private fun closedBySignOut(connection: LiveConnection): Boolean {
        val signedOut = connection.device?.let(signedOutDevices::isSignedOut) ?: false
        if (signedOut) connection.complete()
        return signedOut
    }

    private fun tick() {
        connections.forEach { (userId, list) ->
            list.forEach { connection ->
                try {
                    if (closedBySignOut(connection) || !connection.heartbeat()) disconnect(userId, connection)
                } catch (e: Exception) {
                    log.warn("AI 비서 실시간 연결 하트비트 실패: user={}", userId, e)
                    disconnect(userId, connection)
                }
            }
        }
    }

    /**
     * 서버가 내려가기 시작했다. 웹 서버의 우아한 종료는 열린 SSE 가 닫히길 기다리므로(최대 30초), 그보다 먼저 연결을 닫는다.
     * 그래야 배포가 늦어지지 않고, 앱이 바로 다른 서버에 다시 붙는다
     */
    @EventListener(ContextClosedEvent::class)
    fun closeAll() {
        closing = true
        connections.keys.toList().forEach { userId ->
            connections.remove(userId)?.forEach { runCatching { it.complete() } }
        }
    }

    override fun destroy() {
        scheduler.shutdownNow()
        closeAll()
    }
}
