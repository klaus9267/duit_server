package duit.server.domain.device.repository

import duit.server.domain.device.entity.LoginDevice
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

interface LoginDeviceRepository : JpaRepository<LoginDevice, Long> {

    fun existsByUserIdAndDeviceKey(userId: Long, deviceKey: String): Boolean

    fun existsByUserIdAndSignedInFalseAndAuthTime(userId: Long, authTime: Long): Boolean

    fun findAllByUserId(userId: Long): List<LoginDevice>

    fun findAllByUserIdAndSignedInTrue(userId: Long): List<LoginDevice>

    fun existsByIdAndUserId(id: Long, userId: Long): Boolean

    /** 그 기기에서 연 일지. 잠겨 있으면 null */
    @Query("SELECT d.diaryVaultId FROM LoginDevice d WHERE d.id = :deviceId")
    fun findDiaryVaultId(@Param("deviceId") deviceId: Long): String?

    /**
     * 처음 로그인한 기기의 행을 만든다. 같은 기기의 로그인이 동시에 와도 하나만 만든다. 만든 뒤 [findForUpdate] 로 읽는다.
     *
     * `INSERT IGNORE` 를 쓰지 않는 까닭: 겹친 요청들이 있던 행에 공유 잠금을 함께 쥔 채 [findForUpdate] 의 배타 잠금을 서로 기다린다.
     * 이 구문은 처음부터 배타 잠금을 잡아 하나씩 지나간다
     */
    @Modifying
    @Query(
        """
        INSERT INTO login_devices
            (user_id, device_key, name, platform, session_no, signed_in, auth_time, opened_at, created_at, updated_at)
        VALUES (:userId, :deviceKey, :name, :platform, 1, TRUE, :authTime, :now, :now, :now)
        ON DUPLICATE KEY UPDATE device_key = device_key
        """,
        nativeQuery = true,
    )
    fun insertIfAbsent(
        @Param("userId") userId: Long,
        @Param("deviceKey") deviceKey: String,
        @Param("name") name: String,
        @Param("platform") platform: String,
        @Param("authTime") authTime: Long,
        @Param("now") now: LocalDateTime,
    )

    /**
     * 로그인과 로그아웃이 겹쳐도 하나씩 처리하도록 잠가서 읽는다. 행이 있는 것을 확인하고 부른다 (없는 행을 잠그면 다른 기기의 insert 까지 막는다).
     * 메서드 이름으로 만든 쿼리는 `users` 를 조인해 회원 행까지 잠그므로 직접 쓴다
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM LoginDevice d WHERE d.user.id = :userId AND d.deviceKey = :deviceKey")
    fun findForUpdate(@Param("userId") userId: Long, @Param("deviceKey") deviceKey: String): LoginDevice?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findForUpdateById(id: Long): LoginDevice?

    /** 앱을 연 시각을 적는다. [before] 뒤에 이미 적었으면 그대로 둔다 */
    @Modifying
    @Query("UPDATE LoginDevice d SET d.openedAt = :now WHERE d.id = :deviceId AND d.openedAt < :before")
    fun updateOpenedAt(@Param("deviceId") deviceId: Long, @Param("now") now: LocalDateTime, @Param("before") before: LocalDateTime)

    /** [since] 부터 로그아웃한 적이 있는 기기. 그 뒤 다시 로그인한 기기도 예전 토큰을 가려내야 하므로 함께 준다 */
    @Query(
        "SELECT new duit.server.domain.device.repository.SignedOutDeviceRow(d.id, d.sessionNo, d.signedOutAt) " +
            "FROM LoginDevice d WHERE d.signedOutAt >= :since"
    )
    fun findSignedOutSince(@Param("since") since: LocalDateTime): List<SignedOutDeviceRow>
}

data class SignedOutDeviceRow(val deviceId: Long, val sessionNo: Int, val signedOutAt: LocalDateTime)
