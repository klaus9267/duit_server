package duit.server.domain.admin.repository

import duit.server.domain.admin.entity.BannedIp
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface BannedIpRepository : JpaRepository<BannedIp, Long> {
    fun findByIpAddress(ipAddress: String): BannedIp?

    fun existsByIpAddressAndIsBannedTrue(ipAddress: String): Boolean

    /** 처음 실패한 주소의 행을 만든다. 같은 주소의 실패가 겹쳐도 하나만 만든다. 만든 뒤 [findForUpdateByIpAddress] 로 읽는다 */
    @Modifying
    @Query(
        """
        INSERT INTO banned_ips (ip_address, failure_count, is_banned, last_failure_at, created_at)
        VALUES (:ipAddress, 0, FALSE, :now, :now)
        ON DUPLICATE KEY UPDATE ip_address = ip_address
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(@Param("ipAddress") ipAddress: String, @Param("now") now: LocalDateTime)

    /** 겹친 실패를 빠짐없이 세도록 잠가서 읽는다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findForUpdateByIpAddress(ipAddress: String): BannedIp?
}
