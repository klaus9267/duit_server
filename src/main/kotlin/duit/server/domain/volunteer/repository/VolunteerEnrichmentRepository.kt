package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.entity.VolunteerEnrichment
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface VolunteerEnrichmentRepository : JpaRepository<VolunteerEnrichment, Long> {

    fun findAllByContentKeyIn(contentKeys: Collection<String>): List<VolunteerEnrichment>

    fun findByContentKey(contentKey: String): VolunteerEnrichment?

    @Modifying
    @Query(
        "DELETE FROM VolunteerEnrichment e WHERE e.updatedAt < :before " +
            "AND NOT EXISTS (SELECT 1 FROM VolunteerPosting p WHERE p.contentKey = e.contentKey)"
    )
    fun deleteOrphans(@Param("before") before: LocalDateTime): Int
}
