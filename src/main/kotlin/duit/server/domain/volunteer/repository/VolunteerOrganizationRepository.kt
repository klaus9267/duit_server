package duit.server.domain.volunteer.repository

import duit.server.domain.volunteer.entity.VolunteerOrganization
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface VolunteerOrganizationRepository : JpaRepository<VolunteerOrganization, Long> {

    fun findAllByOrganizationKeyIn(keys: Collection<String>): List<VolunteerOrganization>

    /** 이름 검색. 모집 중인 카드가 많은 기관부터 */
    @Query(
        "SELECT o FROM VolunteerOrganization o WHERE o.name LIKE CONCAT('%', :keyword, '%') OR o.organizationKey LIKE CONCAT('%', :key, '%') " +
            "ORDER BY o.openProgramCount DESC, o.programCount DESC, o.id ASC"
    )
    fun search(@Param("keyword") keyword: String, @Param("key") key: String, pageable: Pageable): List<VolunteerOrganization>

    /** 모집 중인 카드가 많은 기관 (검색어 없이 열었을 때) */
    fun findAllByOpenProgramCountGreaterThanOrderByOpenProgramCountDescIdAsc(count: Int, pageable: Pageable): List<VolunteerOrganization>

    /** 기관의 카드 수를 다시 센다 (모집 중·예정, 전체) */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(
        "UPDATE VolunteerOrganization o SET " +
            "o.openProgramCount = (SELECT COUNT(p) FROM VolunteerProgram p WHERE p.organization = o AND p.listed = true), " +
            "o.programCount = (SELECT COUNT(p) FROM VolunteerProgram p WHERE p.organization = o) " +
            "WHERE o.id IN :ids"
    )
    fun refreshCounts(@Param("ids") ids: Collection<Long>): Int
}
