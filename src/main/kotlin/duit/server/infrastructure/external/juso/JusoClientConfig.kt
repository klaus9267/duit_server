package duit.server.infrastructure.external.juso

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient

@Configuration
class JusoClientConfig {

    @Bean(REST_CLIENT)
    @Qualifier(REST_CLIENT)
    fun jusoRestClient(builder: RestClient.Builder): RestClient = builder.clone()
        .baseUrl("https://business.juso.go.kr")
        .requestFactory(
            SimpleClientHttpRequestFactory().apply {
                setConnectTimeout(3_000)
                setReadTimeout(5_000)
            }
        )
        .build()

    companion object {
        const val REST_CLIENT = "jusoRestClient"
    }
}
