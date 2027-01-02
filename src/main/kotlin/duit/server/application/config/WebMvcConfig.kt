package duit.server.application.config

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.application.common.RequestDates
import duit.server.application.security.AdminAuthorizationInterceptor
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.ConversionService
import org.springframework.format.FormatterRegistry
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAccessor

@Configuration
class WebMvcConfig(
    private val adminAuthorizationInterceptor: AdminAuthorizationInterceptor,
    private val objectMapper: ObjectMapper,
) : WebMvcConfigurer {

    @Value("\${file.upload-dir}")
    private lateinit var uploadDir: String

    override fun extendMessageConverters(converters: MutableList<HttpMessageConverter<*>>) {
        val requestMapper = objectMapper.copy().registerModule(RequestDates.bodyModule())
        // 앱의 ObjectMapper 는 밖에서 받은 글과 저장한 글도 읽는다. 날짜는 요청만 살핀다
        converters.replaceAll { if (it is MappingJackson2HttpMessageConverter) MappingJackson2HttpMessageConverter(requestMapper) else it }
        // 파트에 종류를 적지 않고 보내는 JSON
        converters.add(MappingJackson2HttpMessageConverter(requestMapper).apply { supportedMediaTypes = listOf(MediaType.APPLICATION_OCTET_STREAM) })
    }

    /** 주소에 적은 값을 읽는 법. 날짜와 달이 비어 있으면 적지 않은 것과 같다 */
    override fun addFormatters(registry: FormatterRegistry) {
        registry.addConverter(String::class.java, LocalDate::class.java) { it.readDate(LocalDate::parse) }
        registry.addConverter(String::class.java, YearMonth::class.java) { it.readDate(YearMonth::parse) }
        registry.addConverter(QueryListConverter(registry as ConversionService))
    }

    private fun <T : TemporalAccessor> String.readDate(parse: (String) -> T): T? =
        trim().takeIf(String::isNotEmpty)?.let(parse)?.let(RequestDates::requireAllowed)

    override fun addInterceptors(registry: InterceptorRegistry) {
        // 인터셉터는 @RequireAdmin 이 붙은 핸들러에서만 동작 (preHandle 내부에서 분기)
        registry.addInterceptor(adminAuthorizationInterceptor)
    }

    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry.addResourceHandler("/uploads/**")
            .addResourceLocations("file:$uploadDir/")
            .setCachePeriod(3600) // 1시간 캐싱
    }
}
