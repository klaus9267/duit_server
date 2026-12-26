package duit.server.domain.image.repository

import duit.server.domain.image.entity.PrivateImage
import duit.server.domain.image.entity.PrivateImageId
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface PrivateImageRepository : JpaRepository<PrivateImage, PrivateImageId> {

    @Query("SELECT COUNT(i) FROM PrivateImage i WHERE i.id.userId = :userId")
    fun countByUserId(@Param("userId") userId: Long): Long

    /** 이미 있으면 시각만 바꾼다. 곧 쓸 그림을 [deleteUnused] 가 지우지 않게 한다 */
    @Modifying
    @Query(
        "INSERT INTO private_images (user_id, image_hash, content, last_used_at) VALUES (:userId, :imageHash, :content, :now) " +
            "ON DUPLICATE KEY UPDATE last_used_at = :now",
        nativeQuery = true,
    )
    fun upsert(
        @Param("userId") userId: Long,
        @Param("imageHash") imageHash: String,
        @Param("content") content: ByteArray,
        @Param("now") now: LocalDateTime,
    )

    /** 쓰기 시작했거나 그만 쓴 그림의 시각을 바꾼다 */
    @Modifying
    @Query("UPDATE PrivateImage i SET i.lastUsedAt = :now WHERE i.id.userId = :userId AND i.id.imageHash IN :imageHashes")
    fun touch(
        @Param("userId") userId: Long,
        @Param("imageHashes") imageHashes: Collection<String>,
        @Param("now") now: LocalDateTime,
    )

    /** [before] 뒤로 쓴 적이 없고 [collections] 의 어느 줄도 쓰지 않는 그림. 두 서버가 함께 지워도 서로 기다리다 멈추지 않게 늘 같은 순서로 준다 */
    @Query(
        "SELECT i.id FROM PrivateImage i WHERE i.lastUsedAt < :before AND NOT EXISTS (" +
            "SELECT 1 FROM SyncDocument d WHERE d.id.userId = i.id.userId AND d.id.collection IN :collections " +
            "AND d.imageHash = i.id.imageHash) ORDER BY i.id.userId, i.id.imageHash"
    )
    fun findUnused(
        @Param("before") before: LocalDateTime,
        @Param("collections") collections: Set<String>,
        limit: Limit,
    ): List<PrivateImageId>

    /** 찾은 뒤에 다시 올렸거나 쓰기 시작한 그림은 지우지 않는다 */
    @Modifying
    @Query("DELETE FROM PrivateImage i WHERE i.id = :id AND i.lastUsedAt < :before")
    fun deleteUnused(@Param("id") id: PrivateImageId, @Param("before") before: LocalDateTime): Int
}
