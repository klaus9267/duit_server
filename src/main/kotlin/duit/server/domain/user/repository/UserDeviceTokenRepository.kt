package duit.server.domain.user.repository

import duit.server.domain.user.entity.UserDeviceToken
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface UserDeviceTokenRepository : JpaRepository<UserDeviceToken, Long> {
    fun findByToken(token: String): UserDeviceToken?

    @Query("SELECT t.token FROM UserDeviceToken t WHERE t.user.id = :userId")
    fun findTokensByUserId(@Param("userId") userId: Long): List<String>

    @Query("SELECT t.token FROM UserDeviceToken t WHERE t.loginDevice.id = :loginDeviceId")
    fun findTokensByLoginDeviceId(@Param("loginDeviceId") loginDeviceId: Long): List<String>

    /** 여러 사용자의 토큰을 한 번에 (구독 푸시 발송용) */
    @Query(
        "SELECT new duit.server.domain.user.repository.UserTokenRow(t.user.id, t.token, t.loginDevice.id) " +
            "FROM UserDeviceToken t WHERE t.user.id IN :userIds"
    )
    fun findAllByUserIdIn(@Param("userIds") userIds: Collection<Long>): List<UserTokenRow>

    /** 기기별로 로그인한 앱의 토큰만. 배포된 앱은 화면에 뜨지 않는 푸시를 모른다 */
    @Query(
        "SELECT new duit.server.domain.user.repository.LoginDeviceTokenRow(t.user.id, t.loginDevice.id, t.token) " +
            "FROM UserDeviceToken t WHERE t.user.id IN :userIds AND t.loginDevice.id IS NOT NULL"
    )
    fun findAllOfLoginDevices(@Param("userIds") userIds: Collection<Long>): List<LoginDeviceTokenRow>

    @Modifying
    @Query("DELETE FROM UserDeviceToken t WHERE t.loginDevice.id = :loginDeviceId")
    fun deleteAllByLoginDeviceId(@Param("loginDeviceId") loginDeviceId: Long): Int

    @Modifying
    @Query("DELETE FROM UserDeviceToken t WHERE t.token IN :tokens")
    fun deleteAllByTokenIn(@Param("tokens") tokens: Collection<String>): Int
}

/** [loginDeviceId] 는 기기별로 로그인하는 앱의 토큰에만 있다 */
data class UserTokenRow(val userId: Long, val token: String, val loginDeviceId: Long?)

data class LoginDeviceTokenRow(val userId: Long, val loginDeviceId: Long, val token: String)
