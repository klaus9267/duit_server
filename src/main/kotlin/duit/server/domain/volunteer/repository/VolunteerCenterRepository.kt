package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.entity.VolunteerCenter
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface VolunteerCenterRepository : JpaRepository<VolunteerCenter, Long> {

    fun findAllByCenterCodeIn(codes: Collection<String>): List<VolunteerCenter>

    @Query("SELECT DISTINCT c.areaName FROM VolunteerCenter c WHERE c.areaName IS NOT NULL")
    fun findAreaNames(): List<String>
}
