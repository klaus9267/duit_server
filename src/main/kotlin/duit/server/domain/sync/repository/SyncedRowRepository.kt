package duit.server.domain.sync.repository

import duit.server.domain.sync.entity.SyncedRow
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.NoRepositoryBean
import org.springframework.data.repository.query.Param
import java.io.Serializable

@NoRepositoryBean
interface SyncedRowRepository<R : SyncedRow<ID>, ID : Serializable> : JpaRepository<R, ID> {

    /** [after] 번 뒤로 [upTo] 번까지 바뀐 줄을 바뀐 순서대로 준다. 지운 줄도 준다 */
    @Query(
        "SELECT r FROM #{#entityName} r WHERE r.id.userId = :userId " +
            "AND r.stamp.revision > :after AND r.stamp.revision <= :upTo ORDER BY r.stamp.revision"
    )
    fun findChanged(
        @Param("userId") userId: Long,
        @Param("after") after: Long,
        @Param("upTo") upTo: Long,
        limit: Limit,
    ): List<R>
}
