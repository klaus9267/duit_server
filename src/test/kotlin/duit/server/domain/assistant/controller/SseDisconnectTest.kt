package duit.server.domain.assistant.controller

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.application.exception.GlobalExceptionHandler
import duit.server.infrastructure.external.discord.DiscordService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 앱이 화면을 닫거나 꺼지면 SSE 가 끊긴다. 늘 있는 일이므로 서버 오류로 알리지 않는다.
 * 끊긴 연결에 쓰는 일은 진짜 웹 서버에서만 실패하므로 톰캣을 띄워 확인한다
 */
@DisplayName("SSE: 앱이 연결을 끊었을 때")
class SseDisconnectTest {
    private lateinit var context: ServletWebServerApplicationContext

    @BeforeEach
    fun start() {
        context = SpringApplicationBuilder(TestApp::class.java)
            .properties("server.port=0", "spring.profiles.active=prod", "spring.main.banner-mode=off")
            .properties("spring.config.location=optional:classpath:/none/")
            .run() as ServletWebServerApplicationContext
    }

    @AfterEach
    fun stop() = context.close()

    @Test
    @DisplayName("실시간 알림 연결이 끊겨도 서버 오류 알림을 보내지 않는다")
    fun liveConnection() = verifyQuiet("/live") { it.live.heartbeat() }

    @Test
    @DisplayName("답변 스트림이 끊겨도 서버 오류 알림을 보내지 않는다")
    fun turnStream() = verifyQuiet("/turn") { it.turn.heartbeat() }

    private fun verifyQuiet(path: String, heartbeat: (TestController) -> Boolean) {
        val controller = context.getBean(TestController::class.java)
        val socket = Socket("localhost", context.webServer.port)
        socket.getOutputStream().write("GET $path HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
        val reader = socket.getInputStream().bufferedReader()
        assertTrue(generateSequence { reader.readLine() }.any { it.contains("ping") })
        // 첫 응답을 보낸 요청 스레드가 물러난 뒤, 앱이 꺼진 것처럼 바로 끊는다
        Thread.sleep(100)
        socket.setSoLinger(true, 0)
        socket.close()

        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (heartbeat(controller) && System.nanoTime() < deadline) Thread.sleep(20)

        assertEquals(false, heartbeat(controller), "끊긴 연결은 떼어야 한다")
        assertTrue(controller.finished.await(5, TimeUnit.SECONDS), "요청이 끝나야 한다")
        // 오류 응답은 요청이 끝나기 전에 만들어진다
        val alerts = Mockito.mockingDetails(context.getBean(DiscordService::class.java)).invocations
        assertEquals(emptyList<Any>(), alerts.toList())
    }

    @RestController
    class TestController(private val objectMapper: ObjectMapper) {
        lateinit var live: SseLiveConnection
        lateinit var turn: SseTurnSubscriber
        val finished = CountDownLatch(1)

        @GetMapping("/live")
        fun live(): SseEmitter = emitter().also {
            live = SseLiveConnection(device = null, it, objectMapper)
            live.heartbeat()
        }

        @GetMapping("/turn")
        fun turn(): SseEmitter = emitter().also {
            turn = SseTurnSubscriber(it, objectMapper)
            turn.heartbeat()
        }

        private fun emitter() = SseEmitter(60_000).apply { onCompletion { finished.countDown() } }
    }

    @SpringBootConfiguration
    @ImportAutoConfiguration(
        ServletWebServerFactoryAutoConfiguration::class,
        DispatcherServletAutoConfiguration::class,
        WebMvcAutoConfiguration::class,
        HttpMessageConvertersAutoConfiguration::class,
        JacksonAutoConfiguration::class,
    )
    class TestApp {
        @Bean
        fun controller(objectMapper: ObjectMapper) = TestController(objectMapper)

        @Bean
        fun discordService(): DiscordService = Mockito.mock(DiscordService::class.java)

        @Bean
        fun exceptionHandler(discordService: DiscordService) = GlobalExceptionHandler(discordService, "prod")
    }
}
