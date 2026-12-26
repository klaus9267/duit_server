package duit.server.domain.ward.repository

import duit.server.domain.ward.entity.WardPerson
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDate

interface WardPersonRepository : JpaRepository<WardPerson, Long> {

    @Query("SELECT p FROM WardPerson p WHERE p.ward.id = :wardId AND p.nameHash IN :nameHashes")
    fun findAllByNames(@Param("wardId") wardId: Long, @Param("nameHashes") nameHashes: Collection<String>): List<WardPerson>

    @Query("SELECT p FROM WardPerson p WHERE p.member.id = :memberId")
    fun findByMember(@Param("memberId") memberId: Long): WardPerson?

    @Query("SELECT p.member.id FROM WardPerson p WHERE p.ward.id = :wardId AND p.member IS NOT NULL")
    fun findLinkedMemberIds(@Param("wardId") wardId: Long): List<Long>

    /** 그 달 근무표에 있는데 아직 들어오지 않은 사람들의 가린 이름 (근무표에 적힌 순서) */
    @Query(
        "SELECT p.maskedName FROM WardRosterRow r JOIN r.person p " +
            "WHERE r.roster.ward.id = :wardId AND r.roster.monthStart = :monthStart AND p.member IS NULL ORDER BY r.id"
    )
    fun findWaitingNames(@Param("wardId") wardId: Long, @Param("monthStart") monthStart: LocalDate): List<String>

    /** 들어오지도 않았고 남은 근무표에도 없는 사람 */
    @Query(
        "SELECT p.id FROM WardPerson p WHERE p.ward.id = :wardId AND p.member IS NULL " +
            "AND NOT EXISTS (SELECT 1 FROM WardRosterRow r WHERE r.person = p)"
    )
    fun findUnusedIds(@Param("wardId") wardId: Long): List<Long>
}
