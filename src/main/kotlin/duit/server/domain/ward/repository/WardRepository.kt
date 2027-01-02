package duit.server.domain.ward.repository

import duit.server.domain.ward.dto.AdminWardResponse
import duit.server.domain.ward.entity.Ward
import duit.server.domain.ward.entity.WardInvite
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Limit
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface WardRepository : JpaRepository<Ward, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Ward w WHERE w.id = :wardId")
    fun findForUpdate(@Param("wardId") wardId: Long): Ward?

    @Query("SELECT w FROM Ward w WHERE w.invite.code = :code")
    fun findByInviteCode(@Param("code") code: String): Ward?

    @Query("SELECT w FROM Ward w WHERE w.invite.token = :token")
    fun findByInviteToken(@Param("token") token: String): Ward?

    /** 병원이나 병동 이름에 [keyword] 가 들어간 병동 (운영자가 찾을 때) */
    @Query(
        "SELECT new duit.server.domain.ward.dto.AdminWardResponse(" +
            "w.id, w.hospital, w.name, (SELECT COUNT(m) FROM WardMember m WHERE m.ward = w), w.createdAt) " +
            "FROM Ward w WHERE LOCATE(:keyword, w.hospital) > 0 OR LOCATE(:keyword, w.name) > 0 ORDER BY w.hospital, w.name, w.id"
    )
    fun search(@Param("keyword") keyword: String, limit: Limit): List<AdminWardResponse>

    /** 들어온 사람이 모두 탈퇴한 병동 */
    @Query("SELECT w.id FROM Ward w WHERE NOT EXISTS (SELECT 1 FROM WardMember m WHERE m.ward = w)")
    fun findEmptyIds(): List<Long>

    /** 들어오지도 않았고 남은 근무표에도 없는 사람이 있는 병동 */
    @Query(
        "SELECT DISTINCT p.ward.id FROM WardPerson p WHERE p.member IS NULL " +
            "AND NOT EXISTS (SELECT 1 FROM WardRosterRow r WHERE r.person = p)"
    )
    fun findIdsWithUnusedPeople(): List<Long>
}

/** 지금 쓰이지 않는 코드로 새 초대를 만든다 */
fun WardRepository.newInvite(now: LocalDateTime): WardInvite =
    generateSequence { WardInvite.issue(now) }.first { findByInviteCode(it.code) == null }
