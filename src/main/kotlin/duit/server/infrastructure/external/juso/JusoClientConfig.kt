package duit.server.infrastructure.external.juso

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.SimpleClientHttpRequestFactory
import org.springframework.web.client.RestClient

@Configuration
class JusoClientConfig {

    // 타입만으로는 주입되지 않게 둔다. 다른 외부 연동 클래스는 RestClient 파라미터의 기본값으로 자기 클라이언트를 만든다
    @Bean(REST_CLIENT, defaultCandidate = false)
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
