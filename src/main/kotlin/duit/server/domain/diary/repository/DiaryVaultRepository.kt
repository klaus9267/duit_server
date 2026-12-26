package duit.server.domain.diary.repository

import duit.server.domain.diary.entity.DiaryVault
import duit.server.domain.diary.entity.WrappedDiaryKey
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface DiaryVaultRepository : JpaRepository<DiaryVault, Long> {

    /** 지금 켜져 있는 일지의 ID. 꺼져 있으면 null */
    @Query("SELECT v.vaultId FROM DiaryVault v WHERE v.userId = :userId")
    fun findVaultId(@Param("userId") userId: Long): String?

    /** 켜져 있지 않으면 켠다. 두 기기가 함께 켜도 하나만 켜진다. 켜는 트랜잭션은 이 문장으로 시작하고, 이어서 [findForUpdate] 로 읽는다 */
    @Modifying
    @Query(
        """
        INSERT INTO diary_vaults
            (user_id, vault_id, key_version,
             password_salt, password_memory_kib, password_iterations, password_parallelism, password_wrapped_key,
             recovery_salt, recovery_memory_kib, recovery_iterations, recovery_parallelism, recovery_wrapped_key,
             epoch, revision, created_at, updated_at)
        VALUES
            (:userId, :vaultId, ${DiaryVault.FIRST_KEY_VERSION},
             :#{#passwordKey.salt}, :#{#passwordKey.memoryKib}, :#{#passwordKey.iterations}, :#{#passwordKey.parallelism}, :#{#passwordKey.wrappedKey},
             :#{#recoveryKey.salt}, :#{#recoveryKey.memoryKib}, :#{#recoveryKey.iterations}, :#{#recoveryKey.parallelism}, :#{#recoveryKey.wrappedKey},
             :epoch, 0, :now, :now)
        ON DUPLICATE KEY UPDATE user_id = user_id
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        @Param("userId") userId: Long,
        @Param("vaultId") vaultId: String,
        @Param("passwordKey") passwordKey: WrappedDiaryKey,
        @Param("recoveryKey") recoveryKey: WrappedDiaryKey,
        @Param("epoch") epoch: Long,
        @Param("now") now: LocalDateTime,
    )

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM DiaryVault v WHERE v.userId = :userId")
    fun findForUpdate(@Param("userId") userId: Long): DiaryVault?
}
