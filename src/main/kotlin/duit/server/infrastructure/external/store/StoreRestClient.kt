package duit.server.infrastructure.external.store

import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

/** 앱이 결제를 마치고 기다리는 동안 부르므로 오래 붙잡지 않는다. 답하지 못한 것은 나중에 다시 묻는다 */
internal fun storeRestClient(): RestClient = RestClient.builder()
    .requestFactory(
        JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build())
            .apply { setReadTimeout(Duration.ofSeconds(7)) }
    )
    .build()
