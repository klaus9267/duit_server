package duit.server.application.exception

import duit.server.infrastructure.external.discord.DiscordService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.MultipartAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** 올린 내용을 나누는 일은 진짜 웹 서버가 하므로 톰캣을 띄워 확인한다 */
@DisplayName("깨진 파일 올리기")
class BrokenUploadTest {
    private lateinit var context: ServletWebServerApplicationContext

    @BeforeEach
    fun start() {
        context = SpringApplicationBuilder(TestApp::class.java)
            .properties("server.port=0", "spring.profiles.active=prod", "spring.main.banner-mode=off")
            .properties("spring.config.location=optional:classpath:/none/", "spring.servlet.multipart.max-request-size=2KB")
            .run() as ServletWebServerApplicationContext
    }

    @AfterEach
    fun stop() = context.close()

    @Test
    fun `깨졌거나 너무 큰 것은 보낸 쪽의 잘못으로 답하고 서버 오류 알림을 보내지 않는다`() {
        val part = "--x\r\nContent-Disposition: form-data; name=\"data\"; filename=\"a.png\"\r\n\r\n"

        assertThat(upload("$part abc\r\n--x--\r\n")).isEqualTo(200)
        assertThat(upload("$part abc\r\n--x--\r\n", type = "multipart/form-data")).isEqualTo(400)
        assertThat(upload("$part abc")).isEqualTo(400)
        assertThat(upload("--x--\r\n")).isEqualTo(400)
        assertThat(upload(part + "a".repeat(4096) + "\r\n--x--\r\n")).isEqualTo(413)

        assertThat(Mockito.mockingDetails(context.getBean(DiscordService::class.java)).invocations).isEmpty()
    }

    private fun upload(body: String, type: String = "multipart/form-data; boundary=x"): Int {
        val request = HttpRequest.newBuilder(URI("http://localhost:${context.webServer.port}/upload"))
            .header("Content-Type", type).POST(HttpRequest.BodyPublishers.ofString(body)).build()
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
    }

    @RestController
    class TestController {
        @PostMapping("/upload")
        fun upload(@RequestPart("data") data: MultipartFile): Long = data.size
    }

    // @SpringBootConfiguration 을 붙이면 이 패키지의 다른 테스트가 앱 대신 이것을 띄운다
    @ImportAutoConfiguration(
        ServletWebServerFactoryAutoConfiguration::class,
        DispatcherServletAutoConfiguration::class,
        WebMvcAutoConfiguration::class,
        MultipartAutoConfiguration::class,
        HttpMessageConvertersAutoConfiguration::class,
        JacksonAutoConfiguration::class,
    )
    class TestApp {
        @Bean
        fun controller() = TestController()

        @Bean
        fun discordService(): DiscordService = Mockito.mock(DiscordService::class.java)

        @Bean
        fun exceptionHandler(discordService: DiscordService) = GlobalExceptionHandler(discordService, "prod")
    }
}
