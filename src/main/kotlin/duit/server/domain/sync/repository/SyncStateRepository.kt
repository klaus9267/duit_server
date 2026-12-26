package duit.server.domain.sync.repository

import duit.server.domain.sync.entity.SyncState
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface SyncStateRepository : JpaRepository<SyncState, Long> {

    /**
     * 행이 없으면 만들고, 있으면 잠그기만 한다. 쓰는 트랜잭션은 언제나 이 문장으로 시작한다.
     * 보통 조회로 먼저 확인하면 그때의 스냅숏이 굳어, 잠금을 기다리는 사이에 다른 기기가 쓴 것이 보이지 않는다
     */
    @Modifying
    @Query(
        "INSERT INTO sync_states (user_id, epoch, revision) VALUES (:userId, :epoch, 0) ON DUPLICATE KEY UPDATE epoch = epoch",
        nativeQuery = true,
    )
    fun insertIfAbsent(@Param("userId") userId: Long, @Param("epoch") epoch: Long)

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SyncState s WHERE s.userId = :userId")
    fun findForUpdate(@Param("userId") userId: Long): SyncState?
}
