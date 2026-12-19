package duit.server.domain.admin.repository

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.entity.AdminLoginChallenge
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import java.time.LocalDateTime

interface AdminLoginChallengeRepository : JpaRepository<AdminLoginChallenge, Long> {

    // 같은 요청에 코드를 동시에 여러 번 보내도 시도 횟수 제한을 넘지 못하도록 확인을 직렬화한다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findForUpdateByTokenHash(tokenHash: String): AdminLoginChallenge?

    fun countByAdminAndCreatedAtAfter(admin: Admin, since: LocalDateTime): Long
}
