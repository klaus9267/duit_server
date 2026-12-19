package duit.server.domain.admin.repository

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.entity.AdminLoginFailure
import org.springframework.data.jpa.repository.JpaRepository
import java.time.LocalDateTime

interface AdminLoginFailureRepository : JpaRepository<AdminLoginFailure, Long> {

    fun countByAdminAndCreatedAtAfter(admin: Admin, since: LocalDateTime): Long
}
