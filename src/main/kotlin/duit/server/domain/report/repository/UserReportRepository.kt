package duit.server.domain.report.repository

import duit.server.domain.report.entity.UserReport
import duit.server.domain.report.entity.UserReportStatus
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface UserReportRepository : JpaRepository<UserReport, Long> {

    @Query("SELECT r FROM UserReport r WHERE :status IS NULL OR r.status = :status")
    fun findPage(@Param("status") status: UserReportStatus?, pageable: Pageable): Page<UserReport>

    /** 이 회원들이 지금까지 신고된 횟수 */
    @Query(
        "SELECT new duit.server.domain.report.repository.UserReportCount(r.reported.id, COUNT(r)) FROM UserReport r " +
            "WHERE r.reported.id IN :userIds GROUP BY r.reported.id"
    )
    fun countByReported(@Param("userIds") userIds: Collection<Long>): List<UserReportCount>
}

data class UserReportCount(val userId: Long, val count: Long)
