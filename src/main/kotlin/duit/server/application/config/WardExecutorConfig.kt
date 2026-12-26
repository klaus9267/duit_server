package duit.server.application.config

import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

/** 병동 근무표를 사람들의 달력에 옮기고 알리는 스레드. 하나로 차례대로 해, 달력이 채워진 뒤에 알림이 가고 다른 요청이 쓸 DB 커넥션이 남는다 */
@Configuration
class WardExecutorConfig {
    private val logger = LoggerFactory.getLogger(WardExecutorConfig::class.java)

    @Bean(WARD_EXECUTOR)
    fun wardExecutor(): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = 1
        maxPoolSize = 1
        queueCapacity = QUEUE_CAPACITY
        setThreadNamePrefix("ward-")
        // 달력에 옮길 것은 DB 에 남아 있어 스케줄러가 이어서 한다. 알림은 빠지지만 병동 화면에서 볼 수 있다
        setRejectedExecutionHandler { _, _ -> logger.warn("병동 일이 밀렸거나 서버가 꺼지는 중이라 하나를 건너뛴다") }
        setWaitForTasksToCompleteOnShutdown(true)
        setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS)
    }

    companion object {
        const val WARD_EXECUTOR = "wardExecutor"
        private const val QUEUE_CAPACITY = 1_000
        private const val AWAIT_TERMINATION_SECONDS = 10
    }
}
