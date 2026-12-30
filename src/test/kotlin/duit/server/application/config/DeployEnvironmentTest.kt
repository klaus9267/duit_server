package duit.server.application.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.yaml.snakeyaml.Yaml
import java.io.File

/** 운영 컨테이너는 docker-compose.yml 이 적어 준 환경 변수만 받는다. application.yml 에만 더하면 `.env` 에 값을 넣어도 서버는 모른다 */
@DisplayName("배포 환경 변수")
class DeployEnvironmentTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["app-blue", "app-green"])
    fun `application yml 이 읽는 환경 변수를 컨테이너가 모두 받는다`(service: String) {
        val names = PLACEHOLDER.findAll(File("src/main/resources/application.yml").readText()).map { it.groupValues[1] }.toSet()

        assertThat(names).contains("JWT_SECRET", "WARD_NAME_KEY")
        assertThat(environmentOf(service)).containsAll(names - LOCAL_ONLY)
    }

    @Suppress("UNCHECKED_CAST")
    private fun environmentOf(service: String): Set<String> {
        val compose = Yaml().load<Map<String, Any?>>(File("docker/docker-compose.yml").readText())
        val services = compose["services"] as Map<String, Map<String, Any?>>
        return (services.getValue(service)["environment"] as Map<String, Any?>).keys
    }

    companion object {
        private val PLACEHOLDER = Regex("""\$\{([A-Z][A-Z0-9_]+)""")

        /** 개발할 때 수집을 줄이거나 아직 운영에서 쓰지 않는 값 */
        private val LOCAL_ONLY = setOf("WORK24_LIST_PAGE_LIMIT", "WORK24_DETAIL_LIMIT", "SARAMIN_ACCESS_KE")
    }
}
