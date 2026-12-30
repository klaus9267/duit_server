package duit.server.domain.job.repository

import duit.server.domain.job.entity.JobSyncState
import duit.server.domain.job.entity.SourceType
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface JobSyncStateRepository : JpaRepository<JobSyncState, SourceType> {

    /** 한 출처의 반영을 한 서버씩 하도록 트랜잭션이 끝날 때까지 잠근다. 아직 동기화한 적이 없으면 잠글 행이 없다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT state FROM JobSyncState state WHERE state.sourceType = :sourceType")
    fun lock(@Param("sourceType") sourceType: SourceType): JobSyncState?
}
