package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.entity.VolunteerProgram
import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate
import java.time.LocalDateTime

interface VolunteerProgramRepository : JpaRepository<VolunteerProgram, Long>, VolunteerProgramRepositoryCustom {

    @EntityGraph(attributePaths = ["organization", "event"])
    @Query("SELECT p FROM VolunteerProgram p WHERE p.id IN :ids")
    fun findAllWithOrganizationByIdIn(@Param("ids") ids: Collection<Long>): List<VolunteerProgram>

    @EntityGraph(attributePaths = ["organization", "event"])
    @Query("SELECT p FROM VolunteerProgram p WHERE p.id = :id")
    fun findWithOrganizationById(@Param("id") id: Long): VolunteerProgram?

    /** DU-IT 행사 카드 */
    @EntityGraph(attributePaths = ["organization", "event"])
    @Query("SELECT p FROM VolunteerProgram p WHERE p.event IS NOT NULL")
    fun findAllWithEvent(): List<VolunteerProgram>

    /** 행사가 빠진(지워졌거나 봉사가 아니게 된) 뒤 공고도 없는 카드 */
    @Query(
        "SELECT p FROM VolunteerProgram p WHERE p.event IS NULL AND p.status <> duit.server.domain.volunteer.entity.VolunteerStatus.CLOSED " +
            "AND NOT EXISTS (SELECT 1 FROM VolunteerPosting s WHERE s.program = p)"
    )
    fun findOrphans(): List<VolunteerProgram>

    /** 알림을 기다리는 카드: 피드에 보이고, 아직 알리지 않았거나 다시 열렸다 */
    @EntityGraph(attributePaths = ["organization", "event"])
    @Query(
        "SELECT p FROM VolunteerProgram p WHERE p.listed = true " +
            "AND (p.alertedAt IS NULL OR (p.reopenedAt IS NOT NULL AND p.reopenedAt > p.alertedAt))"
    )
    fun findAwaitingAlert(): List<VolunteerProgram>

    /** 처음 알림을 켤 때: 이미 있는 카드는 새 카드가 아니므로 알린 것으로 둔다 */
    @Modifying
    @Query("UPDATE VolunteerProgram p SET p.alertedAt = :now WHERE p.alertedAt IS NULL")
    fun markAllAlerted(@Param("now") now: LocalDateTime): Int

    fun countByListedTrue(): Long

    /** 북마크 마감 알림: 마감일이 [date] 인 모집 중 카드 */
    @Query("SELECT p.id FROM VolunteerProgram p WHERE p.status = duit.server.domain.volunteer.entity.VolunteerStatus.OPEN AND p.recruitEndDate = :date")
    fun findOpenIdsClosingOn(@Param("date") date: LocalDate): List<Long>
}
