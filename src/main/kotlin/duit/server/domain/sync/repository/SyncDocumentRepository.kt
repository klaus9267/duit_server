package duit.server.domain.sync.repository

import duit.server.domain.sync.entity.SyncDocument
import duit.server.domain.sync.entity.SyncDocumentId
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface SyncDocumentRepository : SyncedRowRepository<SyncDocument, SyncDocumentId> {

    @Query(
        "SELECT d FROM SyncDocument d WHERE d.id.userId = :userId AND d.id.collection = :collection " +
            "AND d.id.itemKey BETWEEN :from AND :to"
    )
    fun findAllByKeyRange(
        @Param("userId") userId: Long,
        @Param("collection") collection: String,
        @Param("from") from: String,
        @Param("to") to: String,
    ): List<SyncDocument>
}
