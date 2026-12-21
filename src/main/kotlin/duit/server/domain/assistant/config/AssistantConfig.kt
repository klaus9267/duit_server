package duit.server.domain.assistant.config

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

/**
 * AI 비서 차례를 돌리는 스레드 풀. 차례는 요청 스레드와 떨어져 돌아 클라이언트가 연결을 끊어도 끝까지 간다.
 * 대기열을 두지 않는다: 풀이 차면 바로 "잠시 후 다시" 로 답한다 (몇 분씩 기다리게 하지 않는다).
 */
@Configuration
@EnableConfigurationProperties(AssistantProperties::class)
class AssistantConfig {

    @Bean(TURN_EXECUTOR)
    fun assistantTurnExecutor(properties: AssistantProperties): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = properties.run.maxConcurrentTurns
        maxPoolSize = properties.run.maxConcurrentTurns
        queueCapacity = 0
        setThreadNamePrefix("assistant-")
        // 배포로 내려갈 때 돌고 있는 차례가 저장될 시간을 준다 (끝내지 못한 차례는 다음 질문 때 중단으로 정리된다)
        setWaitForTasksToCompleteOnShutdown(true)
        setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS)
    }

    @Bean(MAINTENANCE_EXECUTOR)
    fun assistantMaintenanceExecutor(): ThreadPoolTaskExecutor = ThreadPoolTaskExecutor().apply {
        corePoolSize = 2
        maxPoolSize = 2
        queueCapacity = 200
        setThreadNamePrefix("assistant-maint-")
        setWaitForTasksToCompleteOnShutdown(false)
    }

    companion object {
        const val TURN_EXECUTOR = "assistantTurnExecutor"

        /** 사용자가 기다리지 않는 일 (차례가 끝난 뒤 압축) */
        const val MAINTENANCE_EXECUTOR = "assistantMaintenanceExecutor"
        private const val AWAIT_TERMINATION_SECONDS = 25
    }
}
