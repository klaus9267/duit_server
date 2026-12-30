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

    /** 지운 것까지 센다 */
    @Query("SELECT COUNT(d) FROM SyncDocument d WHERE d.id.userId = :userId AND d.id.collection = :collection")
    fun countAll(@Param("userId") userId: Long, @Param("collection") collection: String): Long

    @Query("SELECT COUNT(d) FROM SyncDocument d WHERE d.id.userId = :userId AND d.id.collection = :collection AND d.stamp.deleted = FALSE")
    fun countLive(@Param("userId") userId: Long, @Param("collection") collection: String): Long

    /** 여러 회원의 같은 문서. 지운 것은 빠진다 */
    @Query(
        "SELECT new duit.server.domain.sync.repository.SyncDocumentBody(d.id.userId, d.body) FROM SyncDocument d " +
            "WHERE d.id.userId IN :userIds AND d.id.collection = :collection AND d.id.itemKey = :itemKey AND d.stamp.deleted = FALSE"
    )
    fun findBodies(
        @Param("userIds") userIds: Collection<Long>,
        @Param("collection") collection: String,
        @Param("itemKey") itemKey: String,
    ): List<SyncDocumentBody>
}

data class SyncDocumentBody(val userId: Long, val body: String)
