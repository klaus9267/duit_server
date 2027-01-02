package duit.server.domain.assistant.runtime

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import duit.server.domain.assistant.config.AssistantProperties
import duit.server.domain.assistant.entity.AssistantTurnStatus
import duit.server.domain.assistant.service.AssistantThreadService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * 이 서버에서 도는(또는 막 끝난) 차례의 채널 목록.
 *
 * - 하트비트마다 연결에 주석을 보내고, 도는 차례의 잠금을 늦춘다 (서버가 살아 있다는 표시).
 * - 제한 시간이 한참 지나도 끝나지 않은 차례는 죽은 것으로 보고 닫는다. 잠금을 계속 늦추면 그 사용자는 서버를 다시 켤 때까지 묻지 못한다.
 * - 끝난 채널은 [AssistantProperties.Run.replayRetention] 동안 두어 다시 붙은 클라이언트가 마지막 답을 받게 한다.
 */
@Component
class TurnHub(
    private val properties: AssistantProperties,
    private val threadService: AssistantThreadService,
) : DisposableBean {
    private val log = LoggerFactory.getLogger(javaClass)
    private val channels = ConcurrentHashMap<Long, TurnChannel>()
    private val overdueNanos = properties.run.streamTimeout.plus(OVERDUE_MARGIN).toNanos()
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "assistant-heartbeat").apply { isDaemon = true }
    }

    init {
        val interval = properties.run.heartbeatInterval.toMillis().coerceAtLeast(1_000)
        scheduler.scheduleWithFixedDelay({ tick() }, interval, interval, TimeUnit.MILLISECONDS)
    }

    fun register(channel: TurnChannel) {
        channels[channel.turnId] = channel
    }

    /** 이 사용자의 차례만 찾는다 (다른 사용자의 차례 번호를 알아도 붙지 못한다) */
    fun find(userId: Long, turnId: Long): TurnChannel? = channels[turnId]?.takeIf { it.userId == userId }

    fun running(): Collection<TurnChannel> = channels.values.filterNot { it.isFinished }

    /** 저장된 답을 고치거나 지웠다. 다시 붙는 앱이 고치기 전의 조각을 받지 않게 끝난 채널을 버린다 */
    fun forget(userId: Long, turnId: Long? = null) {
        channels.values.removeIf { it.userId == userId && it.isFinished && (turnId == null || it.turnId == turnId) }
    }

    internal fun tick(now: Long = System.nanoTime()) {
        val retentionNanos = properties.run.replayRetention.toNanos()
        channels.values.forEach { channel ->
            try {
                if (channel.isFinished) {
                    // 멈춰 둔 질문에 이어서 답하면 같은 번호에 새 채널이 들어선다. 그것을 지우지 않게 이 채널일 때만 뺀다
                    if (now - channel.finishedAtNanos > retentionNanos) channels.remove(channel.turnId, channel)
                    return@forEach
                }
                if (now - channel.startedAtNanos > overdueNanos) {
                    log.error("AI 비서 차례가 끝나지 않아 닫습니다: turn={}", channel.turnId)
                    channel.finish(AssistantTurnStatus.FAILED, "error", failure())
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

    private fun failure() = JsonNodeFactory.instance.objectNode().put("code", "ASSISTANT_FAILED").put("message", AssistantRunner.FAILED_TEXT)

    override fun destroy() {
        scheduler.shutdownNow()
    }

    private companion object {
        /** 제한 시간 뒤에 저장까지 마칠 여유 */
        val OVERDUE_MARGIN: Duration = Duration.ofMinutes(1)
    }
}
