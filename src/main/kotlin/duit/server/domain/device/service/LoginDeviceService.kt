package duit.server.domain.device.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.application.security.DeviceSession
import duit.server.application.security.SecurityUtil
import duit.server.application.security.SignedOutDevices
import duit.server.domain.common.extensions.runAfterCommit
import duit.server.domain.device.dto.LoginDeviceRequest
import duit.server.domain.device.dto.LoginDeviceResponse
import duit.server.domain.device.entity.LoginDevice
import duit.server.domain.device.repository.LoginDeviceRepository
import duit.server.domain.device.repository.SignedOutDeviceRow
import duit.server.domain.diary.repository.DiaryVaultRepository
import duit.server.domain.user.repository.UserDeviceTokenRepository
import duit.server.infrastructure.external.firebase.SilentPushSender
import duit.server.infrastructure.external.firebase.SilentPushType
import jakarta.persistence.EntityNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/** 로그인한 기기를 기록하고, 다른 기기에서 로그아웃시킨다 */
@Service
@Transactional(readOnly = true)
class LoginDeviceService(
    private val loginDeviceRepository: LoginDeviceRepository,
    private val userDeviceTokenRepository: UserDeviceTokenRepository,
    private val diaryVaultRepository: DiaryVaultRepository,
    private val signedOutDevices: SignedOutDevices,
    private val silentPushSender: SilentPushSender,
    private val securityUtil: SecurityUtil,
) {

    /** 지금 로그인해 있는 내 기기. 지금 기기가 맨 앞, 나머지는 최근에 연 순서 */
    fun getDevices(): List<LoginDeviceResponse> {
        val userId = securityUtil.getCurrentUserId()
        val currentDeviceId = securityUtil.getCurrentDeviceOrNull()?.deviceId
        val vaultId = diaryVaultRepository.findVaultId(userId)
        return loginDeviceRepository.findAllByUserIdAndSignedInTrue(userId)
            .map { LoginDeviceResponse.from(it, currentDeviceId, vaultId) }
            .sortedWith(compareByDescending<LoginDeviceResponse> { it.current }.thenByDescending { it.openedAt })
    }

    /**
     * 이 기기의 로그인을 기록하고 토큰에 넣을 값을 준다.
     * 앱은 저장해 둔 소셜 로그인으로 스스로 다시 들어온다. 그사이 로그아웃한 기기라면 받지 않는다 (401 DEVICE_SIGNED_OUT)
     *
     * @param authTime 소셜 로그인을 한 시각 (epoch 초)
     * @param opened 사람이 앱을 연 것인지. 화면 없이 도는 동안의 로그인은 마지막으로 연 시각을 바꾸지 않는다
     */
    @Transactional
    fun signIn(
        userId: Long,
        request: LoginDeviceRequest,
        authTime: Long,
        opened: Boolean,
        now: LocalDateTime = LocalDateTime.now(),
    ): DeviceSession {
        requireLoginNotEnded(userId, authTime)

        val isNewDevice = !loginDeviceRepository.existsByUserIdAndDeviceKey(userId, request.key)
        if (isNewDevice) {
            loginDeviceRepository.insertIfAbsent(userId, request.key, request.displayName(), request.platform.name, authTime, now)
        }
        val device = loginDeviceRepository.findForUpdate(userId, request.key)
            ?: throw EntityNotFoundException("사용자를 찾을 수 없습니다: $userId") // 그사이 탈퇴했다
        if (!device.accepts(authTime)) throw ApiException(ErrorCode.DEVICE_SIGNED_OUT)

        device.signIn(request.displayName(), request.platform, request.tidiedAppVersion(), authTime)
        if (opened) device.openedAt = now
        if (isNewDevice) limitDevices(userId, now)
        return device.session
    }

    /** 이 소셜 로그인으로 들어왔던 기기가 로그아웃했으면 받지 않는다. 기기 정보를 보내지 않는 로그인도 여기서 걸린다 */
    fun requireLoginNotEnded(userId: Long, authTime: Long) {
        if (loginDeviceRepository.existsByUserIdAndSignedInFalseAndAuthTime(userId, authTime)) {
            throw ApiException(ErrorCode.DEVICE_SIGNED_OUT)
        }
    }

    /** 내 기기를 로그아웃시킨다. 그 기기의 토큰은 바로 쓸 수 없게 되고 푸시도 가지 않는다. 이미 로그아웃한 기기면 그대로 끝낸다 */
    @Transactional
    fun signOut(deviceId: Long) {
        findMineForUpdate(deviceId)?.let { signOut(it, LocalDateTime.now()) }
    }

    @Transactional
    fun signOutCurrent() = signOut(securityUtil.getCurrentDevice().deviceId)

    /**
     * 지금 요청을 보낸 기기의 행을 잠가서 준다. 이 기기에 무엇을 이어 두는 동안 다른 기기가 로그아웃시키지 못하게 한다.
     * 기기 정보를 보내지 않는 앱이면 null, 그사이 로그아웃했으면 401
     */
    @Transactional
    fun lockCurrentDeviceOrNull(): LoginDevice? = securityUtil.getCurrentDeviceOrNull()?.let { lockSignedIn(it.deviceId) }

    /** [deviceId] 기기에서 잠근 일지를 열었다. 그사이 로그아웃했으면 401 */
    @Transactional
    fun openDiary(deviceId: Long, vaultId: String) = lockSignedIn(deviceId).openDiary(vaultId)

    /** 내 기기의 일지를 잠근다. 그 기기는 비밀번호를 다시 넣어야 일지를 받을 수 있다. 이미 잠겨 있으면 그대로 끝낸다 */
    @Transactional
    fun lockDiary(deviceId: Long) {
        val currentDeviceId = securityUtil.getCurrentDevice().deviceId
        val device = findMineForUpdate(deviceId)?.takeIf { it.diaryVaultId != null } ?: return
        device.lockDiary()
        // 켜져 있는 다른 기기는 다음 요청을 기다리지 않고 바로 일지를 가린다
        if (deviceId != currentDeviceId) {
            silentPushSender.sendAfterCommit(userDeviceTokenRepository.findTokensByLoginDeviceId(deviceId), SilentPushType.DIARY_LOCKED)
        }
    }

    /** 사람이 앱을 열었다. 앱이 오래 떠 있으면 다시 로그인하지 않으므로 여는 때마다 앱이 알린다 */
    @Transactional
    fun markOpened(deviceId: Long, now: LocalDateTime = LocalDateTime.now()) =
        loginDeviceRepository.updateOpenedAt(deviceId, now, before = now.minusMinutes(OPENED_AT_PRECISION_MINUTES))

    fun findSignedOutSince(since: LocalDateTime): List<SignedOutDeviceRow> = loginDeviceRepository.findSignedOutSince(since)

    private fun signOut(device: LoginDevice, now: LocalDateTime) {
        if (!device.signedIn) return
        device.signOut(now)
        val session = device.session
        runAfterCommit { signedOutDevices.add(session.deviceId, session.sessionNo, now) }

        val pushTokens = userDeviceTokenRepository.findTokensByLoginDeviceId(session.deviceId)
        userDeviceTokenRepository.deleteAllByLoginDeviceId(session.deviceId)
        // 켜져 있는 다른 기기는 다음 요청을 기다리지 않고 바로 로그아웃 화면으로 간다
        if (session.deviceId != securityUtil.getCurrentDeviceOrNull()?.deviceId) {
            silentPushSender.sendAfterCommit(pushTokens, SilentPushType.DEVICE_SIGNED_OUT)
        }
    }

    /** 내 기기의 행을 잠가서 준다. 없는 행을 잠그지 않도록 내 기기인지부터 확인한다 */
    private fun findMineForUpdate(deviceId: Long): LoginDevice? {
        if (!loginDeviceRepository.existsByIdAndUserId(deviceId, securityUtil.getCurrentUserId())) {
            throw EntityNotFoundException("기기를 찾을 수 없습니다")
        }
        return loginDeviceRepository.findForUpdateById(deviceId)
    }

    private fun lockSignedIn(deviceId: Long): LoginDevice =
        loginDeviceRepository.findForUpdateById(deviceId)?.takeIf { it.signedIn } ?: throw ApiException(ErrorCode.DEVICE_SIGNED_OUT)

    // 앱을 지웠다 깔 때마다 새 기기가 되므로 수가 끝없이 늘지 않게 한다
    private fun limitDevices(userId: Long, now: LocalDateTime) {
        val (signedIn, signedOut) = loginDeviceRepository.findAllByUserId(userId).partition { it.signedIn }
        signedIn.sortedByDescending { it.openedAt }.drop(MAX_SIGNED_IN_DEVICES).forEach { signOut(it, now) }
        signedOut.sortedByDescending { it.signedOutAt }.drop(MAX_SIGNED_OUT_DEVICES).let(loginDeviceRepository::deleteAllInBatch)
    }

    companion object {
        const val MAX_SIGNED_IN_DEVICES = 20
        const val MAX_SIGNED_OUT_DEVICES = 50

        /** 앱을 자주 여닫아도 이보다 자주 적지 않는다 */
        private const val OPENED_AT_PRECISION_MINUTES = 5L
    }
}
