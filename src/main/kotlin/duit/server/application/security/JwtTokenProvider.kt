package duit.server.application.security

import io.jsonwebtoken.*
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.util.*
import javax.crypto.SecretKey

@Component
class JwtTokenProvider(
    @Value("\${jwt.secret}")
    private val secretKey: String,
    
    @Value("\${jwt.access-token-validity}")
    private val accessTokenValidityInMilliseconds: Long,

    @Value("\${jwt.admin-token-validity:43200000}")
    private val adminTokenValidityInMilliseconds: Long = 43_200_000,
) {

    private val key: SecretKey by lazy {
        Keys.hmacShaKeyFor(secretKey.toByteArray(StandardCharsets.UTF_8))
    }

    // JwtParser 는 불변·스레드 안전이라 요청마다 새로 만들지 않는다
    private val parser: JwtParser by lazy {
        Jwts.parser().verifyWith(key).build()
    }

    /**
     * 사용자 토큰 (소셜 로그인). 관리자인 사용자여도 관리자 API 는 쓸 수 없다.
     * @param device 어느 기기의 로그인인지. 기기 정보를 보내지 않는 앱이면 null
     */
    fun createAccessToken(userId: Long, device: DeviceSession? = null): String =
        createToken(userId, accessTokenValidityInMilliseconds) {
            device?.let { claim(DEVICE_CLAIM, it.deviceId).claim(DEVICE_SESSION_CLAIM, it.sessionNo) }
        }

    /** 관리자 토큰. 관리자 로그인(인증 코드 확인 포함)으로만 발급하고, 관리자 API 는 이 토큰만 받는다 (AdminAccess) */
    fun createAdminAccessToken(userId: Long): String =
        createToken(userId, adminTokenValidityInMilliseconds) { claim(ADMIN_CLAIM, true) }

    private fun createToken(userId: Long, validityInMilliseconds: Long, extraClaims: JwtBuilder.() -> Unit): String {
        val now = Date()
        return Jwts.builder()
            .subject(userId.toString())
            .claim("userId", userId)
            .apply(extraClaims)
            .issuedAt(now)
            .expiration(Date(now.time + validityInMilliseconds))
            .signWith(key, Jwts.SIG.HS256)
            .compact()
    }

    /**
     * 서명·만료를 검증하고 userId 를 주체로 하는 인증 객체를 만든다. 유효하지 않으면 null. 관리자 토큰이면 ROLE_ADMIN 을 더한다.
     * 기기에서 로그인한 토큰이면 `details` 에 [DeviceSession] 을 둔다. 그 기기가 로그아웃했는지는 JwtAuthenticationFilter 가 본다.
     * 검증과 userId 추출을 한 번의 파싱으로 한다 — 둘을 따로 하면 요청마다 서명 검증을 두 번 한다 (performance H-17)
     */
    fun getAuthenticationOrNull(token: String): Authentication? {
        val claims = try {
            getClaims(token)
        } catch (e: JwtException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        val userId = claims.get("userId", Integer::class.java).toLong()
        val authorities = if (claims[ADMIN_CLAIM] == true) ADMIN_AUTHORITIES else USER_AUTHORITIES
        return UsernamePasswordAuthenticationToken(userId, null, authorities).apply { details = deviceSession(claims) }
    }

    private fun deviceSession(claims: Claims): DeviceSession? {
        val deviceId = claims[DEVICE_CLAIM] as? Number ?: return null
        val sessionNo = claims[DEVICE_SESSION_CLAIM] as? Number ?: return null
        return DeviceSession(deviceId.toLong(), sessionNo.toInt())
    }

    /**
     * JWT 토큰에서 Claims 추출
     */
    private fun getClaims(token: String): Claims {
        return parser.parseSignedClaims(token).payload
    }

    companion object {
        const val ROLE_ADMIN = "ROLE_ADMIN"
        private const val ADMIN_CLAIM = "admin"
        private const val DEVICE_CLAIM = "did"
        private const val DEVICE_SESSION_CLAIM = "dsn"
        private val USER_AUTHORITIES = listOf(SimpleGrantedAuthority("ROLE_USER"))
        private val ADMIN_AUTHORITIES = USER_AUTHORITIES + SimpleGrantedAuthority(ROLE_ADMIN)
    }
}
