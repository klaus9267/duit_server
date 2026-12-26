package duit.server.domain.assistant

import duit.server.domain.assistant.config.AssistantProperties
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver
import org.springframework.boot.context.properties.source.ConfigurationPropertySources
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.MutablePropertySources
import org.springframework.core.io.FileSystemResource
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.math.BigDecimal

/**
 * 운영 컨테이너는 docker-compose.yml 이 적어 준 환경 변수만 받는다. 비서 설정이 그 목록에서 빠지면 운영에서 켤 수 없고,
 * compose 가 빈 값을 넘기면 application.yml 의 기본값 대신 빈 문자열이 들어가 서버가 뜨지 않는다.
 * (src/test/resources/application.yml 이 main 의 것을 가리므로 다른 테스트는 운영 설정 파일을 읽지 않는다)
 */
@DisplayName("AI 비서 배포 설정")
class AssistantDeployConfigTest {

    private val mainYaml = File("src/main/resources/application.yml")
    private val composeYaml = File("docker/docker-compose.yml")

    @Test
    @DisplayName("application.yml 의 비서 환경 변수는 블루·그린 컨테이너 모두에 같은 기본값으로 넘어간다")
    fun composePassesEveryAssistantVariable() {
        val expected = assistantPlaceholders()
        assertTrue(expected.size >= 10, "비서 환경 변수를 읽지 못했다: $expected")

        assertAll(APP_SERVICES.flatMap { service ->
            val environment = composeEnvironment(service)
            expected.map { (name, default) ->
                Executable {
                    assertNotNull(environment[name], "$service 에 $name 이 없다")
                    assertEquals("\${$name:-$default}", environment[name], "$service.$name 의 기본값이 application.yml 과 다르다")
                }
            }
        })
    }

    @Test
    @DisplayName("블루·그린 컨테이너는 비서 차례가 정리·저장될 시간보다 오래 기다린 뒤 강제 종료한다")
    fun stopGracePeriodCoversTurnDrain() {
        val drain = AssistantProperties().run.shutdownGrace.plusSeconds(SAVE_AND_MARGIN_SECONDS)

        assertAll(APP_SERVICES.map { service ->
            Executable {
                val period = composeService(service)["stop_grace_period"]?.toString()
                assertNotNull(period, "$service 에 stop_grace_period 가 없다 (docker 기본 10초면 저장 전에 강제 종료된다)")
                val seconds = SECONDS.matchEntire(period.orEmpty())?.groupValues?.get(1)?.toLong()
                assertNotNull(seconds, "$service.stop_grace_period 는 초 단위로 적는다: $period")
                assertTrue(seconds!! >= drain.seconds, "$service.stop_grace_period($period) 가 ${drain.seconds}초보다 짧다")
            }
        })
    }

    @Test
    @DisplayName(".env 에 아무것도 없을 때 compose 가 넘기는 값으로 운영 설정이 묶이고 비서는 꺼져 있다")
    fun bindsWithComposeDefaults() {
        val properties = bind(composeRendered("app-blue"))

        assertAll(
            { assertFalse(properties.enabled) },
            { assertEquals("", properties.llm.apiKey) },
            { assertEquals("https://apis.opengateway.ai/v1", properties.llm.baseUrl) },
            { assertEquals("deepseek/deepseek-v4.1-flash-eco", properties.llm.model) },
            { assertEquals(emptyList<String>(), properties.llm.fallbackModels) },
            { assertEquals("high", properties.llm.reasoningEffort) },
            { assertEquals("", properties.llm.userIdSalt) },
            { assertEquals(30, properties.limits.dailyMessagesPerUser) },
            { assertEquals(10, properties.limits.newUserDailyMessages) },
            { assertEquals(60, properties.limits.plusDailyMessages) },
            { assertEquals(0, BigDecimal("0.05").compareTo(properties.limits.dailyCostPerUserUsd)) },
            { assertEquals(0, BigDecimal("0.20").compareTo(properties.limits.plusDailyCostUsd)) },
            { assertEquals(0, BigDecimal("0.60").compareTo(properties.limits.globalDailyCostUsd)) },
            { assertEquals(0, BigDecimal("10.00").compareTo(properties.limits.globalMonthlyCostUsd)) },
        )
    }

    @Test
    @DisplayName("운영에서 켤 때 넣는 값(키·솔트·대체 모델·한도)이 그대로 묶인다")
    fun bindsOperatorValues() {
        val properties = bind(
            composeRendered("app-blue") + mapOf(
                "ASSISTANT_ENABLED" to "true",
                "OPENGATEWAY_API_KEY" to "sk-test",
                "ASSISTANT_USER_ID_SALT" to "salt",
                "ASSISTANT_FALLBACK_MODELS" to "a/model-1,b/model-2",
                "ASSISTANT_DAILY_MESSAGES" to "20",
                "ASSISTANT_GLOBAL_MONTHLY_COST_USD" to "8.00",
            )
        )

        assertAll(
            { assertTrue(properties.enabled) },
            { assertEquals("sk-test", properties.llm.apiKey) },
            { assertEquals("salt", properties.llm.userIdSalt) },
            { assertEquals(listOf("a/model-1", "b/model-2"), properties.llm.fallbackModels) },
            { assertEquals(20, properties.limits.dailyMessagesPerUser) },
            { assertEquals(0, BigDecimal("8.00").compareTo(properties.limits.globalMonthlyCostUsd)) },
        )
    }

    /** application.yml 의 `assistant` 아래 `${이름:기본값}` 들 */
    private fun assistantPlaceholders(): Map<String, String> {
        val section = Yaml().load<Map<String, Any?>>(mainYaml.readText())["assistant"]
        return leaves(section).mapNotNull { PLACEHOLDER.matchEntire(it)?.destructured }
            .associate { (name, default) -> name to default }
    }

    private fun leaves(node: Any?): List<String> = when (node) {
        is Map<*, *> -> node.values.flatMap(::leaves)
        is List<*> -> node.flatMap(::leaves)
        null -> emptyList()
        else -> listOf(node.toString())
    }

    @Suppress("UNCHECKED_CAST")
    private fun composeService(service: String): Map<String, Any?> {
        val compose = Yaml().load<Map<String, Any?>>(composeYaml.readText())
        return (compose["services"] as Map<String, Map<String, Any?>>).getValue(service)
    }

    @Suppress("UNCHECKED_CAST")
    private fun composeEnvironment(service: String): Map<String, String> =
        (composeService(service)["environment"] as Map<String, Any?>).mapValues { (_, value) -> value?.toString().orEmpty() }

    /** .env 가 비었을 때 compose 가 컨테이너에 넣는 값 (`${이름:-기본값}` → 기본값) */
    private fun composeRendered(service: String): Map<String, String> =
        composeEnvironment(service).mapValues { (_, value) -> COMPOSE_DEFAULT.matchEntire(value)?.groupValues?.get(1) ?: value }

    private fun bind(environment: Map<String, String>): AssistantProperties {
        val sources = MutablePropertySources().apply {
            addLast(MapPropertySource("compose", environment))
            YamlPropertySourceLoader().load("application", FileSystemResource(mainYaml)).forEach(::addLast)
        }
        val binder = Binder(ConfigurationPropertySources.from(sources), PropertySourcesPlaceholdersResolver(sources))
        return binder.bindOrCreate("assistant", Bindable.of(AssistantProperties::class.java))
    }

    companion object {
        private val APP_SERVICES = listOf("app-blue", "app-green")
        private val PLACEHOLDER = Regex("""\$\{([A-Z0-9_]+):(.*)}""")
        private val COMPOSE_DEFAULT = Regex("""\$\{[A-Z0-9_]+:-(.*)}""")
        private val SECONDS = Regex("""(\d+)s""")

        /** AssistantRunner 의 저장 시간(4초)과 나머지 빈 정리에 줄 여유 */
        private const val SAVE_AND_MARGIN_SECONDS = 10L
    }
}
