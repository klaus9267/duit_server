package duit.server.domain.diary.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.application.security.SecurityUtil
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.common.extensions.toEpochMillis
import duit.server.domain.device.repository.LoginDeviceRepository
import duit.server.domain.device.service.LoginDeviceService
import duit.server.domain.diary.dto.DiaryKeysRequest
import duit.server.domain.diary.dto.DiaryTurnOnRequest
import duit.server.domain.diary.dto.DiaryVaultResponse
import duit.server.domain.diary.entity.DiaryVault
import duit.server.domain.diary.repository.DiaryEntryRepository
import duit.server.domain.diary.repository.DiaryPhotoRepository
import duit.server.domain.diary.repository.DiaryVaultRepository
import jakarta.persistence.EntityNotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate
import java.time.LocalDateTime

/**
 * 잠근 일지("다른 기기에서도 보기")를 켜고 끄고, 이 기기에서 연다. 잠그고 푸는 일은 폰이 한다.
 * 비밀번호와 복구 코드는 서버로 오지 않으므로, 맞는지도 폰이 열쇠를 풀어 보고 안다.
 *
 * 클래스에 `@Transactional` 을 붙이지 않는다. 켜 둔 일지를 고치는 일은 [DiaryVaultAccess] 가 여는 트랜잭션에서 한다
 */
@Service
class DiaryVaultService(
    private val diaryVaultRepository: DiaryVaultRepository,
    private val diaryEntryRepository: DiaryEntryRepository,
    private val diaryPhotoRepository: DiaryPhotoRepository,
    private val diaryVaultAccess: DiaryVaultAccess,
    private val loginDeviceRepository: LoginDeviceRepository,
    private val loginDeviceService: LoginDeviceService,
    private val transactionTemplate: TransactionTemplate,
    private val securityUtil: SecurityUtil,
) {

    @Transactional(readOnly = true)
    fun getVault(): DiaryVaultResponse {
        val userId = securityUtil.getCurrentUserId()
        val deviceId = securityUtil.getCurrentDevice().deviceId
        val vault = diaryVaultRepository.findByIdOrNull(userId)
            ?: throw EntityNotFoundException("다른 기기에서도 보기를 켜지 않았습니다")
        return respond(vault, open = loginDeviceRepository.findDiaryVaultId(deviceId) == vault.vaultId)
    }

    /** 켜고 이 기기에서 연다. 응답을 받지 못해 다시 보낸 것이면 있던 것을 그대로 준다 */
    fun turnOn(request: DiaryTurnOnRequest, now: LocalDateTime = LocalDateTime.now()): DiaryVaultResponse {
        val userId = securityUtil.getCurrentUserId()
        val deviceId = securityUtil.getCurrentDevice().deviceId
        val passwordKey = request.passwordKey.toEntity()
        val recoveryKey = request.recoveryKey.toEntity()

        return transactionTemplate.executeRetryingDeadlock {
            diaryVaultRepository.insertIfAbsent(userId, request.vaultId, passwordKey, recoveryKey, epoch = now.toEpochMillis(), now)
            val vault = diaryVaultRepository.findForUpdate(userId)
                ?: throw EntityNotFoundException("사용자를 찾을 수 없습니다: $userId") // 그사이 탈퇴했다
            if (vault.vaultId != request.vaultId) throw ApiException(ErrorCode.DIARY_ALREADY_ON)
            loginDeviceService.openDiary(deviceId, vault.vaultId)
            respond(vault, open = true)
        }
    }

    /** 비밀번호나 복구 코드를 바꾼다. 그것으로 감싼 열쇠만 바뀌고 장은 그대로다 */
    fun changeKeys(request: DiaryKeysRequest): DiaryVaultResponse {
        require(request.passwordKey != null || request.recoveryKey != null) { "바꿀 열쇠를 하나는 보내 주세요" }

        val userId = securityUtil.getCurrentUserId()
        return diaryVaultAccess.write(userId, securityUtil.getCurrentDevice().deviceId, request.vaultId) { vault ->
            val passwordKey = request.passwordKey?.toEntity() ?: vault.passwordKey
            val recoveryKey = request.recoveryKey?.toEntity() ?: vault.recoveryKey
            // 완전히 같으면 응답을 받지 못해 다시 보낸 것이다
            if (passwordKey != vault.passwordKey || recoveryKey != vault.recoveryKey) {
                if (request.keyVersion != vault.keyVersion) throw ApiException(ErrorCode.DIARY_KEYS_CHANGED)
                vault.changeKeys(passwordKey, recoveryKey)
            }
            respond(vault, open = true)
        }
    }

    /** 끄고 계정의 장, 사진, 열쇠를 모두 지운다. 비밀번호를 잊어도 새로 시작할 수 있게 잠긴 기기에서도 된다. 이미 꺼져 있으면 그대로 끝낸다 */
    fun turnOff(vaultId: String) {
        val userId = securityUtil.getCurrentUserId()
        securityUtil.getCurrentDevice() // 기기별 로그인 토큰만 받는다

        diaryVaultAccess.lock(userId) { vault ->
            // 늦게 도착한 요청이 새로 켠 일지를 지우지 않게 한다
            if (vault.vaultId != vaultId) throw ApiException(ErrorCode.DIARY_VAULT_CHANGED)
            diaryEntryRepository.deleteAllByUserId(userId)
            diaryPhotoRepository.deleteAllByUserId(userId)
            diaryVaultRepository.delete(vault)
        }
    }

    /** 이 기기에서 비밀번호나 복구 코드로 일지를 열었다 */
    @Transactional
    fun open(vaultId: String) {
        val userId = securityUtil.getCurrentUserId()
        val deviceId = securityUtil.getCurrentDevice().deviceId

        if (diaryVaultRepository.findVaultId(userId) != vaultId) throw ApiException(ErrorCode.DIARY_VAULT_CHANGED)
        loginDeviceService.openDiary(deviceId, vaultId)
    }

    private fun respond(vault: DiaryVault, open: Boolean) =
        DiaryVaultResponse.from(vault, entryCount = diaryEntryRepository.countWritten(vault.userId!!), open)
}
