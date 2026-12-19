package duit.server.infrastructure.external

import duit.server.infrastructure.external.job.alio.AlioJobFetcher
import duit.server.infrastructure.external.job.hospital.HospitalJobFetcher
import duit.server.infrastructure.external.juso.JusoClientConfig
import duit.server.infrastructure.external.juso.JusoGeocoder
import duit.server.infrastructure.external.volunteer.v1365.V1365Client
import duit.server.infrastructure.external.volunteer.vms.VmsClient
import duit.server.infrastructure.external.volunteer.vms.VmsRecruitPageClient
import duit.server.support.IntegrationTestSupport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.stereotype.Component
import org.springframework.test.util.AopTestUtils
import org.springframework.web.client.RestClient

@DisplayName("외부 연동 클라이언트의 RestClient 주입")
class ExternalRestClientInjectionTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var context: ApplicationContext

    private fun restClientHolders(): Map<Class<*>, List<RestClient>> =
        context.getBeansWithAnnotation(Component::class.java).values
            .map { AopTestUtils.getUltimateTargetObject<Any>(it) }
            .filter { it.javaClass.name.startsWith("duit.server.infrastructure.external.") }
            .associate { bean ->
                bean.javaClass to bean.javaClass.declaredFields
                    .filter { RestClient::class.java.isAssignableFrom(it.type) }
                    .mapNotNull { field -> field.apply { isAccessible = true }.get(bean) as RestClient? }
            }
            .filterValues { it.isNotEmpty() }

    @Test
    fun `주소 API 클라이언트는 주소 검색에만 들어가고 다른 외부 클라이언트는 자기 클라이언트를 쓴다`() {
        val juso = context.getBean(JusoClientConfig.REST_CLIENT, RestClient::class.java)
        val holders = restClientHolders()

        assertThat(holders.keys).contains(
            JusoGeocoder::class.java, V1365Client::class.java, VmsClient::class.java, VmsRecruitPageClient::class.java,
            AlioJobFetcher::class.java, HospitalJobFetcher::class.java,
        )
        assertThat(holders.getValue(JusoGeocoder::class.java)).containsExactly(juso)
        holders.filterKeys { it != JusoGeocoder::class.java }.forEach { (holder, clients) ->
            assertThat(clients).describedAs(holder.simpleName).noneMatch { it === juso }
        }
    }
}
