package duit.server.domain.duty.repository

import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.sync.repository.SyncedRowRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface DutyTypeRepository : SyncedRowRepository<DutyType, DutyTypeId> {

    @Query("SELECT t FROM DutyType t WHERE t.id.userId = :userId")
    fun findAllByUserId(@Param("userId") userId: Long): List<DutyType>

    @Query("SELECT COUNT(t) FROM DutyType t WHERE t.id.userId = :userId")
    fun countByUserId(@Param("userId") userId: Long): Long
}
