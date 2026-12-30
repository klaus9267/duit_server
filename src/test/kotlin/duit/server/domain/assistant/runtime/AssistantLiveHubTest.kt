package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.IntNode
import duit.server.application.security.DeviceSession
import duit.server.application.security.SignedOutDevices
import duit.server.domain.assistant.config.AssistantProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.context.SmartLifecycle
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import java.time.LocalDateTime
import java.util.function.Supplier

@DisplayName("AssistantLiveHub: 실시간 연결")
class AssistantLiveHubTest {

    @Test
    @DisplayName("서버가 내려가면 웹 서버가 열린 요청을 기다리기 전에 연결을 닫는다")
    fun closesBeforeWebServerDrains() {
        val connection = FakeConnection()
        val webServer = WebServerLike { connection.completed }
        val context = AnnotationConfigApplicationContext().apply {
            registerBean(AssistantLiveHub::class.java, Supplier { AssistantLiveHub(AssistantProperties(), SignedOutDevices()) })
            registerBean(WebServerLike::class.java, Supplier { webServer })
            refresh()
        }
        val hub = context.getBean(AssistantLiveHub::class.java)
        hub.connect(1, connection)

        context.close()

        assertEquals(true, webServer.closedWhenStopping)
        assertEquals(0, hub.connectionCount(1))
    }

    @Test
    @DisplayName("내려가는 중에 붙은 연결도 닫는다")
    fun closesConnectionsMadeWhileClosing() {
        val hub = AssistantLiveHub(AssistantProperties(), SignedOutDevices())
        hub.closeAll()
        val late = FakeConnection()
        hub.connect(1, late)
        assertTrue(late.completed)
        assertEquals(0, hub.connectionCount(1))
        hub.destroy()
    }

    @Test
    @DisplayName("연결해 둔 사이에 로그아웃한 기기에는 보내지 않고 닫는다")
    fun closesConnectionsOfSignedOutDevices() {
        val signedOutDevices = SignedOutDevices()
        val hub = AssistantLiveHub(AssistantProperties(), signedOutDevices)
        val signedOut = FakeConnection(DeviceSession(deviceId = 1, sessionNo = 1))
        val others = listOf(FakeConnection(DeviceSession(deviceId = 2, sessionNo = 1)), FakeConnection(device = null))
        (others + signedOut).forEach { hub.connect(1, it) }

        signedOutDevices.add(deviceId = 1, sessionNo = 2, signedOutAt = LocalDateTime.now())
        hub.publish(1, "turn", IntNode(1))

        assertEquals(0, signedOut.received)
        assertTrue(signedOut.completed)
        assertEquals(listOf(1, 1), others.map { it.received })
        assertEquals(2, hub.connectionCount(1))
        hub.destroy()
    }

    private class FakeConnection(override val device: DeviceSession? = null) : LiveConnection {
        var completed = false
        var received = 0
        override fun send(name: String, data: JsonNode): Boolean {
            received++
            return !completed
        }

        override fun heartbeat() = !completed
        override fun complete() {
            completed = true
        }
    }

    /** 우아한 종료처럼 빈을 없애기 전에 멈춘다 */
    private class WebServerLike(private val closed: () -> Boolean) : SmartLifecycle {
        private var running = false
        var closedWhenStopping: Boolean? = null
        override fun start() {
            running = true
        }

        override fun stop() {
            closedWhenStopping = closed()
            running = false
        }

        override fun isRunning() = running
    }
}
