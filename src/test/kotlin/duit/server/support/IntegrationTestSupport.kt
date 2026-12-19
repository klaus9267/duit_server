package duit.server.support

import com.fasterxml.jackson.databind.ObjectMapper
import duit.server.application.security.JwtTokenProvider
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.BeforeEach
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.cache.CacheManager
import org.springframework.context.annotation.Import
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.transaction.annotation.Transactional

@SpringBootTest
@Import(TestRedisConfig::class, TestFirebaseConfig::class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
abstract class IntegrationTestSupport {

    @Autowired
    protected lateinit var mockMvc: MockMvc

    @Autowired
    protected lateinit var entityManager: EntityManager

    @Autowired
    protected lateinit var objectMapper: ObjectMapper

    @Autowired
    protected lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var cacheManager: CacheManager

    @BeforeEach
    fun clearCaches() {
        cacheManager.cacheNames.forEach { cacheManager.getCache(it)?.clear() }
    }

    /** 사용자 토큰 (소셜 로그인). 관리자인 사용자여도 관리자 API 는 403 */
    protected fun authHeader(userId: Long): String =
        "Bearer ${jwtTokenProvider.createAccessToken(userId)}"

    /** 관리자 토큰 (관리자 로그인). 관리자 API 를 부를 때 쓴다 */
    protected fun adminAuthHeader(userId: Long): String =
        "Bearer ${jwtTokenProvider.createAdminAccessToken(userId)}"
}
