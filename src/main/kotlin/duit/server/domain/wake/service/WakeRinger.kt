package duit.server.domain.wake.service

import duit.server.application.config.PushExecutorConfig
import duit.server.domain.common.extensions.runAfterCommit
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.device.entity.DevicePlatform
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.domain.wake.entity.WakeAlarm
import duit.server.infrastructure.external.firebase.FCMService
import duit.server.infrastructure.external.firebase.SilentPushSender
import duit.server.infrastructure.external.firebase.SilentPushType
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.Executor

/**
 * 자는 사람의 폰과 태블릿을 울리고 끄는 푸시. 그 순간에만 뜻이 있으므로 알림함에는 남기지 않는다.
 * 스스로 켜 둔 기능이라 구독 알림을 껐더라도 태블릿은 울린다
 */
@Component
class WakeRinger(
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val fcmService: FCMService,
    private val silentPushSender: SilentPushSender,
    @Qualifier(PushExecutorConfig.PUSH_EXECUTOR) private val pushExecutor: Executor,
) {

    /** 폰이 답이 없어 태블릿을 대신 울린다. @return 울릴 태블릿이 있는지 */
    fun ringTablets(alarm: WakeAlarm): Boolean {
        val tokens = findTokens(alarm, platforms = DevicePlatform::isTablet)
        ring(tokens, "wake_ring", alarm, "일어날 시간이에요", "폰이 답이 없어서 태블릿이 대신 울려요")
        return tokens.isNotEmpty()
    }

    /** 같이 일어나는 사람이 아직 자는 사람의 폰을 한 번 더 울린다. @param name 깨우는 사람 */
    fun nudge(alarm: WakeAlarm, name: String) = ring(
        userDeviceTokenRepository.findTokensByLoginDeviceId(alarm.phone.loginDevice.id!!),
        "wake_nudge", alarm, "${name}님이 깨우고 있어요", "일어났으면 알려 주세요",
    )

    /** [answeredBy] 기기에서 일어났다고 답했다. 다른 폰에 남은 예비 알람과 울리던 태블릿을 끈다. 폰 두 대에 로그인했으면 둘 다 울린다 */
    fun hush(alarm: WakeAlarm, answeredBy: Long?) {
        val tokens = findTokens(alarm, except = answeredBy) { it.isPhone || (alarm.rangTablet && it.isTablet) }
        silentPushSender.sendAfterCommit(tokens, SilentPushType.AWAKE)
    }

    private fun findTokens(alarm: WakeAlarm, except: Long? = null, platforms: (DevicePlatform) -> Boolean): List<String> =
        userDeviceTokenRepository.findTokensByPlatforms(alarm.phone.userId!!, DevicePlatform.entries.filter(platforms), except)

    private fun ring(tokens: List<String>, type: String, alarm: WakeAlarm, title: String, body: String) {
        if (tokens.isEmpty()) return
        val data = mapOf(
            "type" to type,
            "dutyDate" to alarm.dutyDate.toString(),
            "kind" to alarm.kind.name,
            "ringsAt" to alarm.ringsAt.toEpochMillis().toString(),
        )
        runAfterCommit { pushExecutor.execute { fcmService.sendAlarmsToComplete(tokens, title, body, data, RINGS_FOR) } }
    }

    companion object {
        /** 이보다 늦게 닿으면 이미 일어났거나 늦은 뒤다 */
        private val RINGS_FOR: Duration = Duration.ofMinutes(15)
    }
}
