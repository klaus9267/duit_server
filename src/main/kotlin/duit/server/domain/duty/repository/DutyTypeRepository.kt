package duit.server.domain.duty.repository

import duit.server.domain.duty.entity.DutyType
import duit.server.domain.duty.entity.DutyTypeDetail
import duit.server.domain.duty.entity.DutyTypeId
import duit.server.domain.sync.repository.SyncedRowRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface DutyTypeRepository : SyncedRowRepository<DutyType, DutyTypeId> {

    @Query("SELECT t FROM DutyType t WHERE t.id.userId = :userId")
    fun findAllByUserId(@Param("userId") userId: Long): List<DutyType>

    @Query("SELECT COUNT(t) FROM DutyType t WHERE t.id.userId = :userId")
    fun countByUserId(@Param("userId") userId: Long): Long

    /** 지운 종류도 준다. 지난 근무표가 아직 가리키고 있을 수 있다 */
    @Query(
        "SELECT new duit.server.domain.duty.repository.DutyTypeRow(t.id.userId, t.id.typeId, t.detail) FROM DutyType t " +
            "WHERE t.id.userId IN :userIds"
    )
    fun findDetails(@Param("userIds") userIds: Collection<Long>): List<DutyTypeRow>
}

data class DutyTypeRow(val userId: Long, val typeId: String, val detail: DutyTypeDetail)
