package duit.server.application.config

import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class JacksonConfig {

    /**
     * 요청 본문의 목록에 섞인 null 을 받지 않는다 (400). 코틀린 타입만으로는 `List<Long>` 에도 null 이 들어와 쓰는 곳에서 500 이 난다.
     * 목록 안의 목록까지는 보지 않는다
     */
    @Bean
    fun kotlinModule(): KotlinModule = KotlinModule.Builder().enable(KotlinFeature.NewStrictNullChecks).build()
}
