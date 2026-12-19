package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.entity.VolunteerBookmark
import duit.server.domain.volunteer.entity.VolunteerProgram
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface VolunteerBookmarkRepository : JpaRepository<VolunteerBookmark, Long> {

    fun findByUserIdAndProgramId(userId: Long, programId: Long): VolunteerBookmark?

    @Query("SELECT b.program.id FROM VolunteerBookmark b WHERE b.user.id = :userId AND b.program.id IN :programIds")
    fun findBookmarkedProgramIds(@Param("userId") userId: Long, @Param("programIds") programIds: Collection<Long>): List<Long>

    /** 최근에 북마크한 순. [beforeId] 보다 앞의 북마크만 (커서) */
    @EntityGraph(attributePaths = ["program", "program.organization"])
    @Query(
        "SELECT b FROM VolunteerBookmark b WHERE b.user.id = :userId AND (:beforeId IS NULL OR b.id < :beforeId) " +
            "ORDER BY b.id DESC"
    )
    fun findPage(@Param("userId") userId: Long, @Param("beforeId") beforeId: Long?, pageable: Pageable): List<VolunteerBookmark>

    /** 카드를 북마크한 사용자 (알림 대상). 푸시·북마크 알림 설정은 부르는 쪽이 본다 */
    @EntityGraph(attributePaths = ["user", "program"])
    fun findAllByProgramIdIn(programIds: Collection<Long>): List<VolunteerBookmark>

    fun countByProgramId(programId: Long): Long

    /** 카드를 합칠 때: 대상 카드에도 북마크한 사용자의 북마크 (옮기면 겹친다) */
    @Query(
        "SELECT b.id FROM VolunteerBookmark b WHERE b.program.id = :fromId AND b.user.id IN " +
            "(SELECT t.user.id FROM VolunteerBookmark t WHERE t.program.id = :toId)"
    )
    fun findOverlappingIds(@Param("fromId") fromId: Long, @Param("toId") toId: Long): List<Long>

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE VolunteerBookmark b SET b.program = :to WHERE b.program = :from")
    fun moveAll(@Param("from") from: VolunteerProgram, @Param("to") to: VolunteerProgram): Int
}
