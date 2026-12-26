package duit.server.domain.diary.repository

import duit.server.domain.diary.entity.DiaryPhoto
import duit.server.domain.diary.entity.DiaryPhotoId
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface DiaryPhotoRepository : JpaRepository<DiaryPhoto, DiaryPhotoId> {

    @Query("SELECT COUNT(p) FROM DiaryPhoto p WHERE p.id.userId = :userId")
    fun countByUserId(@Param("userId") userId: Long): Long

    /** 이미 있으면 시각만 바꾼다. 곧 쓸 사진을 [deleteUnused] 가 지우지 않게 한다 */
    @Modifying
    @Query(
        "INSERT INTO diary_photos (user_id, photo_hash, content, last_used_at) VALUES (:userId, :photoHash, :content, :now) " +
            "ON DUPLICATE KEY UPDATE last_used_at = :now",
        nativeQuery = true,
    )
    fun upsert(
        @Param("userId") userId: Long,
        @Param("photoHash") photoHash: String,
        @Param("content") content: ByteArray,
        @Param("now") now: LocalDateTime,
    )

    /** 장에 새로 붙이거나 장에서 떼는 사진의 시각을 바꾼다. 있는 사진 수를 준다 */
    @Modifying
    @Query("UPDATE DiaryPhoto p SET p.lastUsedAt = :now WHERE p.id.userId = :userId AND p.id.photoHash IN :photoHashes")
    fun touch(
        @Param("userId") userId: Long,
        @Param("photoHashes") photoHashes: Collection<String>,
        @Param("now") now: LocalDateTime,
    ): Int

    /**
     * [touch] 가 찾은 사진. 바꾼 시각으로 가려낸다:
     * 그사이 다른 트랜잭션이 지운 사진도 이 트랜잭션의 스냅숏에는 예전 시각으로 남아 있다
     */
    @Query(
        "SELECT p.id.photoHash FROM DiaryPhoto p " +
            "WHERE p.id.userId = :userId AND p.id.photoHash IN :photoHashes AND p.lastUsedAt = :now"
    )
    fun findTouched(
        @Param("userId") userId: Long,
        @Param("photoHashes") photoHashes: Collection<String>,
        @Param("now") now: LocalDateTime,
    ): Set<String>

    /** [before] 뒤로 쓴 적이 없고 어느 장도 쓰지 않는 사진. 두 서버가 함께 지워도 서로 기다리다 멈추지 않게 늘 같은 순서로 준다 */
    @Query(
        "SELECT p.id FROM DiaryPhoto p WHERE p.lastUsedAt < :before AND NOT EXISTS (" +
            "SELECT 1 FROM DiaryEntry e WHERE e.id.userId = p.id.userId AND e.photoHash = p.id.photoHash) " +
            "ORDER BY p.id.userId, p.id.photoHash"
    )
    fun findUnused(@Param("before") before: LocalDateTime, limit: Limit): List<DiaryPhotoId>

    /** 찾은 뒤에 다시 올렸거나 장에 붙인 사진은 지우지 않는다 */
    @Modifying
    @Query("DELETE FROM DiaryPhoto p WHERE p.id = :id AND p.lastUsedAt < :before")
    fun deleteUnused(@Param("id") id: DiaryPhotoId, @Param("before") before: LocalDateTime): Int

    @Modifying
    @Query("DELETE FROM DiaryPhoto p WHERE p.id.userId = :userId")
    fun deleteAllByUserId(@Param("userId") userId: Long)
}
