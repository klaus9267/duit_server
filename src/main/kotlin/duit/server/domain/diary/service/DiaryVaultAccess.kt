package duit.server.domain.diary.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.domain.common.extensions.executeRetryingDeadlock
import duit.server.domain.device.repository.LoginDeviceRepository
import duit.server.domain.diary.entity.DiaryVault
import duit.server.domain.diary.repository.DiaryVaultRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionTemplate

/**
 * 켜 둔 일지를 찾아 준다. 요청이 말한 일지가 지금 켜진 것인지, 이 기기에서 열려 있는지는 여기서만 확인한다.
 *
 * 고칠 때는 [DiaryVault] 행을 트랜잭션의 첫 문장으로 잠근다. 그래서 한 사람의 저장, 끄기, 열쇠 바꾸기가 한 줄로 서고, 끈 뒤에 늦은 장이 남지 않는다.
 * 행이 있는지는 앞선 트랜잭션에서 따로 본다. 없는 행을 잠그면 다른 회원이 켜는 것까지 막고, 같은 트랜잭션에서 보면 그때의 스냅숏이 굳어
 * 잠금을 기다리는 사이에 저장된 장이 보이지 않는다. 그래서 [write] 와 [lock] 은 트랜잭션 밖에서만 부를 수 있다.
 *
 * 탈퇴와 엇갈려 되돌려지면 처음부터 한 번 더 한다. 그래서 고치는 일은 DB 만 바꾸고, 다른 기기에 알리는 일은 커밋한 뒤에 한다
 */
@Component
class DiaryVaultAccess(
    private val diaryVaultRepository: DiaryVaultRepository,
    private val loginDeviceRepository: LoginDeviceRepository,
    private val transactionTemplate: TransactionTemplate,
) {

    /** 이 기기에서 열어 둔 일지. 읽기만 하므로 잠그지 않는다. 어느 일지인지 말하지 않는 요청(사진)이면 [vaultId] 를 비운다 */
    fun findOpened(userId: Long, deviceId: Long, vaultId: String? = null): DiaryVault =
        diaryVaultRepository.findByIdOrNull(userId).requireOpened(deviceId, vaultId)

    /** 이 기기에서 열어 둔 일지를 잠그고 고친다 */
    @Transactional(propagation = Propagation.NEVER)
    fun <T : Any> write(userId: Long, deviceId: Long, vaultId: String? = null, action: (DiaryVault) -> T): T =
        lock(userId) { action(it.requireOpened(deviceId, vaultId)) } ?: throw ApiException(ErrorCode.DIARY_VAULT_CHANGED)

    /** 켜져 있으면 잠그고 고친다. 꺼져 있으면 아무 일도 하지 않고 null 을 준다 */
    @Transactional(propagation = Propagation.NEVER)
    fun <T : Any> lock(userId: Long, action: (DiaryVault) -> T): T? {
        if (!diaryVaultRepository.existsById(userId)) return null
        return transactionTemplate.executeRetryingDeadlock { diaryVaultRepository.findForUpdate(userId)?.let(action) }
    }

    private fun DiaryVault?.requireOpened(deviceId: Long, vaultId: String?): DiaryVault {
        val openedVaultId = loginDeviceRepository.findDiaryVaultId(deviceId)
        // 이미 없어진 일지는 비밀번호를 다시 넣어도 열 수 없다. 그래서 잠겼다는 것보다 먼저 알린다
        if (this == null || this.vaultId != (vaultId ?: openedVaultId ?: this.vaultId)) throw ApiException(ErrorCode.DIARY_VAULT_CHANGED)
        if (this.vaultId != openedVaultId) throw ApiException(ErrorCode.DIARY_LOCKED)
        return this
    }
}
