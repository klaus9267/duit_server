package duit.server.infrastructure.external

import duit.server.infrastructure.external.job.hospital.HospitalJobFetcher
import duit.server.infrastructure.external.juso.JusoClientConfig
import duit.server.infrastructure.external.juso.JusoGeocoder
import duit.server.support.IntegrationTestSupport
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.test.util.AopTestUtils
import org.springframework.util.ClassUtils
import org.springframework.web.client.RestClient

@DisplayName("외부 연동 RestClient 주입")
class RestClientInjectionTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var context: ApplicationContext

    private val jusoClient: RestClient by lazy { context.getBean(JusoClientConfig.REST_CLIENT, RestClient::class.java) }

    /** duit.server 빈이 가진 RestClient 필드 (빈 이름, 필드 이름, 값) */
    private val restClientFields: List<Triple<String, String, Any?>> by lazy {
        context.getBeansOfType(Any::class.java, false, false)
            .mapValues { (_, bean) -> AopTestUtils.getUltimateTargetObject<Any>(bean) }
            .filterValues { ClassUtils.getUserClass(it).name.startsWith("duit.server.") }
            .flatMap { (name, bean) ->
                ClassUtils.getUserClass(bean).declaredFields
                    .filter { it.type == RestClient::class.java }
                    .map { field -> Triple(name, field.name, field.apply { isAccessible = true }.get(bean)) }
            }
    }

    @Test
    fun `기본값으로 자기 클라이언트를 만드는 연동은 자기 클라이언트를 쓴다`() {
        assertTrue(restClientFields.any { (name, _, _) -> context.getType(name) == HospitalJobFetcher::class.java })
        val misrouted = restClientFields
            .filter { (name, _, client) -> client === jusoClient && context.getType(name) != JusoGeocoder::class.java }
            .map { (name, field, _) -> "$name.$field" }

        assertTrue(misrouted.isEmpty(), "주소 API 클라이언트를 받은 곳: $misrouted")
    }

    @Test
    fun `JusoGeocoder 는 주소 API 클라이언트를 받는다`() {
        val geocoder = AopTestUtils.getUltimateTargetObject<JusoGeocoder>(context.getBean(JusoGeocoder::class.java))
        val client = JusoGeocoder::class.java.getDeclaredField("restClient").apply { isAccessible = true }.get(geocoder)

        assertSame(jusoClient, client)
    }
}
