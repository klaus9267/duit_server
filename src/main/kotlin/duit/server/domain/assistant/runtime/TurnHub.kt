package duit.server.domain.assistant.runtime

import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.service.AssistantThreadService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * 이 서버에서 도는(또는 막 끝난) 차례의 채널 목록.
 *
 * - 하트비트마다 연결에 주석을 보내고, 도는 차례의 잠금을 늦춘다 (서버가 살아 있다는 표시).
 * - 끝난 채널은 [AssistantProperties.Run.replayRetention] 동안 두어 다시 붙은 클라이언트가 마지막 답을 받게 한다.
 */
@Component
class TurnHub(
    private val properties: AssistantProperties,
    private val threadService: AssistantThreadService,
) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val channels = ConcurrentHashMap<Long, TurnChannel>()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "assistant-heartbeat").apply { isDaemon = true }
    }

    init {
        val interval = properties.run.heartbeatInterval.toMillis().coerceAtLeast(1_000)
        scheduler.scheduleWithFixedDelay(::tick, interval, interval, TimeUnit.MILLISECONDS)
    }

    fun register(channel: TurnChannel) {
        channels[channel.turnId] = channel
    }

    /** 이 사용자의 차례만 찾는다 (다른 사용자의 차례 번호를 알아도 붙지 못한다) */
    fun find(userId: Long, turnId: Long): TurnChannel? = channels[turnId]?.takeIf { it.userId == userId }

    fun running(): Collection<TurnChannel> = channels.values.filterNot { it.isFinished }

    private fun tick() {
        val retentionNanos = properties.run.replayRetention.toNanos()
        val now = System.nanoTime()
        channels.values.forEach { channel ->
            try {
                if (channel.isFinished) {
                    if (now - channel.finishedAtNanos > retentionNanos) channels.remove(channel.turnId)
                    return@forEach
                }
                channel.heartbeat()
                if (!threadService.renew(channel.userId, channel.runToken)) {
                    log.warn("AI 비서 차례 잠금을 늦추지 못했습니다: turn={}", channel.turnId)
                }
            } catch (e: Exception) {
                log.warn("AI 비서 하트비트 실패: turn={}", channel.turnId, e)
            }
        }
    }

    override fun destroy() {
        scheduler.shutdownNow()
    }
}
