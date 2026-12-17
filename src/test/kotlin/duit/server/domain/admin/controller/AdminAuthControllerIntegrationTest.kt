package duit.server.domain.admin.controller

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.repository.BannedIpRepository
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultHandlers.print
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@DisplayName("Admin Auth API 통합 테스트")
class AdminAuthControllerIntegrationTest : IntegrationTestSupport() {

    @Autowired
    private lateinit var passwordEncoder: PasswordEncoder

    private lateinit var adminUser: User
    private lateinit var admin: Admin

    @BeforeEach
    fun setUp() {
        adminUser = TestFixtures.user(nickname = "관리자유저", providerId = "admin-provider")
        entityManager.persist(adminUser)

        admin = TestFixtures.admin(
            user = adminUser,
            adminId = "testadmin",
            password = passwordEncoder.encode("password1234")
        )
        entityManager.persist(admin)

        entityManager.flush()
        entityManager.clear()
    }

    @Nested
    @DisplayName("POST /api/v1/admin/auth/login - 관리자 로그인")
    inner class LoginTests {

        @Nested
        @DisplayName("성공")
        inner class Success {

            @Test
            @DisplayName("올바른 아이디와 비밀번호로 로그인한다")
            fun loginSuccess() {
                val requestBody = objectMapper.writeValueAsString(
                    mapOf("adminId" to "testadmin", "password" to "password1234")
                )

                mockMvc.perform(
                    post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
                )
                    .andDo(print())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$.accessToken").isString)
            }
        }

        @Nested
        @DisplayName("실패")
        inner class Failure {

            @Test
            @DisplayName("존재하지 않는 아이디로 로그인하면 에러를 반환한다")
            fun wrongAdminId() {
                val requestBody = objectMapper.writeValueAsString(
                    mapOf("adminId" to "wrongadmin", "password" to "password1234")
                )

                mockMvc.perform(
                    post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("잘못된 비밀번호로 로그인하면 에러를 반환한다")
            fun wrongPassword() {
                val requestBody = objectMapper.writeValueAsString(
                    mapOf("adminId" to "testadmin", "password" to "wrongpassword")
                )

                mockMvc.perform(
                    post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("차단된 IP에서 로그인하면 에러를 반환한다")
            fun bannedIp() {
                val bannedIp = TestFixtures.bannedIp(
                    ipAddress = "127.0.0.1",
                    failureCount = 5,
                    isBanned = true
                )
                entityManager.persist(bannedIp)
                entityManager.flush()
                entityManager.clear()

                val requestBody = objectMapper.writeValueAsString(
                    mapOf("adminId" to "testadmin", "password" to "password1234")
                )

                mockMvc.perform(
                    post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
                )
                    .andDo(print())
                    .andExpect(status().isConflict)
            }

            @Test
            @DisplayName("adminId가 빈 값이면 에러를 반환한다")
            fun emptyAdminId() {
                val requestBody = objectMapper.writeValueAsString(
                    mapOf("adminId" to "", "password" to "password1234")
                )

                mockMvc.perform(
                    post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }

            @Test
            @DisplayName("password가 빈 값이면 에러를 반환한다")
            fun emptyPassword() {
                val requestBody = objectMapper.writeValueAsString(
                    mapOf("adminId" to "testadmin", "password" to "")
                )

                mockMvc.perform(
                    post("/api/v1/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
                )
                    .andDo(print())
                    .andExpect(status().isBadRequest)
            }
        }
    }

    @Nested
    @DisplayName("로그인 실패를 세는 접속 주소")
    inner class ClientAddressTests {

        @Autowired
        private lateinit var bannedIpRepository: BannedIpRepository

        @Autowired
        private lateinit var transactionManager: PlatformTransactionManager

        private val addresses = listOf("203.0.113.50", "198.51.100.20", "203.0.113.99", "8.8.8.8")

        // 실패 기록은 REQUIRES_NEW 로 커밋되어 테스트 트랜잭션과 함께 롤백되지 않는다
        @AfterEach
        fun cleanUp() {
            TransactionTemplate(transactionManager).apply {
                propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
            }.executeWithoutResult {
                addresses.forEach { ip -> bannedIpRepository.findByIpAddress(ip)?.let(bannedIpRepository::delete) }
            }
        }

        private fun failLogin(forwardedFor: String?, peer: String = "127.0.0.1") =
            mockMvc.perform(
                post("/api/v1/admin/auth/login")
                    .with { it.apply { remoteAddr = peer } }
                    .apply { forwardedFor?.let { header("X-Forwarded-For", it) } }
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(mapOf("adminId" to "testadmin", "password" to "wrong")))
            ).also {
                // 운영에서는 요청마다 트랜잭션이 따로라 매번 새로 읽는다. 테스트 트랜잭션에 남은 엔티티를 비워 같게 맞춘다
                entityManager.clear()
            }

        @Test
        @DisplayName("프록시를 거친 요청은 프록시가 붙인 주소로 실패를 세고 5회 뒤 막는다")
        fun countsByProxyAddedAddress() {
            (1..5).forEach { i -> failLogin("10.0.0.$i, 192.0.2.$i, 203.0.113.50").andExpect(status().isBadRequest) }

            failLogin("8.8.8.8, 203.0.113.50").andExpect(status().isConflict)
            assertNull(bannedIpRepository.findByIpAddress("8.8.8.8"))
        }

        @Test
        @DisplayName("프록시를 거치지 않은 요청은 접속 주소로 센다")
        fun directRequestIgnoresHeader() {
            failLogin("203.0.113.99", peer = "198.51.100.20").andExpect(status().isBadRequest)

            assertEquals(1, bannedIpRepository.findByIpAddress("198.51.100.20")?.failureCount)
            assertNull(bannedIpRepository.findByIpAddress("203.0.113.99"))
        }
    }

    @Nested
    @DisplayName("POST /api/v1/admin/auth/register - 제공하지 않는 엔드포인트")
    inner class RegisterRemovedTests {

        private fun adminCount(): Long =
            entityManager.createQuery("SELECT COUNT(a) FROM Admin a", Long::class.javaObjectType).singleResult

        private fun callRegister(callerId: Long?, targetUserId: Long?) =
            mockMvc.perform(
                post("/api/v1/admin/auth/register")
                    .apply { callerId?.let { header("Authorization", authHeader(it)) } }
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            mapOf("userId" to targetUserId, "adminId" to "newadmin", "password" to "newpassword1234")
                        )
                    )
            ).andDo(print())

        @Test
        @DisplayName("로그인한 관리자가 호출해도 404를 반환하고 관리자가 생성되지 않는다")
        fun notFoundForAdmin() {
            val target = TestFixtures.user(nickname = "대상유저", providerId = "target-provider").also(entityManager::persist)
            entityManager.flush()
            val before = adminCount()

            callRegister(adminUser.id, target.id).andExpect(status().isNotFound)

            assertEquals(before, adminCount())
        }

        @Test
        @DisplayName("로그인한 일반 사용자가 본인을 대상으로 호출해도 404를 반환하고 관리자가 생성되지 않는다")
        fun notFoundForNormalUser() {
            val normal = TestFixtures.user(nickname = "일반유저", providerId = "normal-provider").also(entityManager::persist)
            entityManager.flush()
            val before = adminCount()

            callRegister(normal.id, normal.id).andExpect(status().isNotFound)

            assertEquals(before, adminCount())
        }

        @Test
        @DisplayName("인증 없이 호출하면 401을 반환한다")
        fun unauthorized() {
            callRegister(null, adminUser.id).andExpect(status().isUnauthorized)
        }
    }
}
