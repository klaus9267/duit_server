package duit.server.domain.diary.repository

import duit.server.domain.diary.entity.DiaryEntry
import duit.server.domain.diary.entity.DiaryEntryId
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface DiaryEntryRepository : JpaRepository<DiaryEntry, DiaryEntryId> {

    // 키가 둘이면 findAllById 는 장마다 조회한다
    @Query("SELECT e FROM DiaryEntry e WHERE e.id.userId = :userId AND e.id.entryId IN :entryIds")
    fun findAllByEntryIds(@Param("userId") userId: Long, @Param("entryIds") entryIds: Collection<String>): List<DiaryEntry>

    /** [after] 번 뒤로 [upTo] 번까지 바뀐 장을 바뀐 순서대로 준다. 지운 장도 준다 */
    @Query(
        "SELECT e FROM DiaryEntry e WHERE e.id.userId = :userId " +
            "AND e.revision > :after AND e.revision <= :upTo ORDER BY e.revision"
    )
    fun findChanged(
        @Param("userId") userId: Long,
        @Param("after") after: Long,
        @Param("upTo") upTo: Long,
        limit: Limit,
    ): List<DiaryEntry>

    /** 지운 장까지 센다 */
    @Query("SELECT COUNT(e) FROM DiaryEntry e WHERE e.id.userId = :userId")
    fun countByUserId(@Param("userId") userId: Long): Long

    /** 지우지 않은 장 수 */
    @Query("SELECT COUNT(e) FROM DiaryEntry e WHERE e.id.userId = :userId AND e.deleted = FALSE")
    fun countWritten(@Param("userId") userId: Long): Long

    @Modifying
    @Query("DELETE FROM DiaryEntry e WHERE e.id.userId = :userId")
    fun deleteAllByUserId(@Param("userId") userId: Long)
}
