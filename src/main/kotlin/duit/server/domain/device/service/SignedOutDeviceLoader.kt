package duit.server.domain.device.service

import duit.server.application.common.ThrottledLogger
import duit.server.application.security.SignedOutDevices
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Duration
import java.time.LocalDateTime

/**
 * 로그아웃한 기기를 [SignedOutDevices] 로 읽어 온다. 서버가 뜰 때 토큰 유효 기간만큼, 그 뒤로는 새로 로그아웃한 것만 읽는다.
 *
 * - 이 서버에서 한 로그아웃은 커밋 뒤 바로 반영된다. 다른 서버(blue-green 의 상대)에서 한 것은 [REFRESH_MILLIS] 안에 따라온다
 * - DB 가 안 되면 마지막으로 읽은 값으로 계속 판단하고, 되살아나면 놓친 때부터 이어 읽는다. DB 장애로 로그인이 풀리지 않는다
 */
@Component
class SignedOutDeviceLoader(
    private val loginDeviceService: LoginDeviceService,
    private val signedOutDevices: SignedOutDevices,
    @Value("\${jwt.access-token-validity}") accessTokenValidityMillis: Long,
) : SmartInitializingSingleton {
    private val log = ThrottledLogger(LoggerFactory.getLogger(javaClass))
    private val tokenValidity: Duration = Duration.ofMillis(accessTokenValidityMillis)

    private var lastReadAt: LocalDateTime? = null

    // 요청을 받기 전에 채워 둔다
    override fun afterSingletonsInstantiated() = refresh()

    @Scheduled(fixedDelay = REFRESH_MILLIS, initialDelay = REFRESH_MILLIS)
    fun refresh() = refresh(LocalDateTime.now())

    @Synchronized
    internal fun refresh(now: LocalDateTime) {
        try {
            loginDeviceService.findSignedOutSince(lastReadAt?.minus(OVERLAP) ?: now.minus(tokenValidity))
                .forEach { signedOutDevices.add(it.deviceId, it.sessionNo, it.signedOutAt) }
            lastReadAt = now
            signedOutDevices.forgetSignedOutBefore(now.minus(tokenValidity).minus(OVERLAP))
        } catch (e: RuntimeException) {
            log.warn("로그아웃한 기기 목록을 읽지 못해 마지막으로 읽은 목록을 씁니다", e)
        }
    }

    companion object {
        private const val REFRESH_MILLIS = 10_000L

        /** 로그아웃 시각을 정한 뒤 커밋이 늦어진 것도 놓치지 않게 조금 겹쳐 읽는다 */
        private val OVERLAP: Duration = Duration.ofMinutes(1)
    }
}
