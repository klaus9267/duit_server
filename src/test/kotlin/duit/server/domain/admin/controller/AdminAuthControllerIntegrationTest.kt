package duit.server.domain.admin.controller

import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.entity.AdminTrustedDevice
import duit.server.domain.admin.repository.AdminLoginChallengeRepository
import duit.server.domain.admin.repository.BannedIpRepository
import duit.server.domain.admin.service.AdminAuthService
import duit.server.domain.admin.service.AdminLoginSecrets
import duit.server.domain.user.entity.User
import duit.server.support.IntegrationTestSupport
import duit.server.support.fixture.TestFixtures
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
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
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultHandlers.print
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDateTime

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
            @DisplayName("올바른 아이디와 비밀번호여도 신뢰 기기가 아니면 토큰 대신 인증 코드 확인을 요구한다")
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
                    .andExpect(jsonPath("$.verificationRequired").value(true))
                    .andExpect(jsonPath("$.challengeToken").isString)
                    .andExpect(jsonPath("$.expiresInSeconds").value(300))
                    .andExpect(jsonPath("$.accessToken").doesNotExist())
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
    @DisplayName("관리자 계정별 비밀번호 실패 한도")
    inner class PasswordFailureLimitTests {

        @Autowired
        private lateinit var bannedIpRepository: BannedIpRepository

        @Autowired
        private lateinit var transactionManager: PlatformTransactionManager

        private val addresses = (1..AdminAuthService.MAX_PASSWORD_FAILURES + 2).map { "198.51.100.${100 + it}" }

        // 접속 주소별 실패 기록은 REQUIRES_NEW 로 커밋되어 테스트 트랜잭션과 함께 롤백되지 않는다
        @AfterEach
        fun cleanUp() {
            TransactionTemplate(transactionManager).apply {
                propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
            }.executeWithoutResult {
                addresses.forEach { ip -> bannedIpRepository.findByIpAddress(ip)?.let(bannedIpRepository::delete) }
            }
        }

        private fun login(ip: String, password: String, deviceToken: String? = null) =
            mockMvc.perform(
                post("/api/v1/admin/auth/login")
                    .header("X-Forwarded-For", ip)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            mapOf("adminId" to "testadmin", "password" to password, "deviceToken" to deviceToken)
                        )
                    )
            ).andDo(print()).also {
                entityManager.flush()
                entityManager.clear()
            }

        private fun failFromDifferentAddresses() =
            addresses.take(AdminAuthService.MAX_PASSWORD_FAILURES).forEach { ip ->
                login(ip, "wrong-password").andExpect(status().isBadRequest)
            }

        @Test
        @DisplayName("여러 주소에서 비밀번호가 한도만큼 틀리면 새 주소에서 맞는 비밀번호를 보내도 같은 400 을 준다")
        fun answersLikeWrongPasswordAfterLimit() {
            failFromDifferentAddresses()

            login(addresses[AdminAuthService.MAX_PASSWORD_FAILURES], "password1234")
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.message").value("아이디 또는 비밀번호가 일치하지 않습니다"))
        }

        @Test
        @DisplayName("한도에 닿아도 인증을 마친 기기에서는 맞는 비밀번호로 로그인한다")
        fun trustedDeviceStillLogsIn() {
            entityManager.persist(
                AdminTrustedDevice(
                    admin = entityManager.getReference(Admin::class.java, admin.id),
                    tokenHash = AdminLoginSecrets.hash("trusted-device-token"),
                    ipAddress = "203.0.113.7",
                    userAgent = null,
                    expiresAt = LocalDateTime.now().plusDays(1),
                )
            )
            entityManager.flush()
            entityManager.clear()
            failFromDifferentAddresses()

            login(addresses[AdminAuthService.MAX_PASSWORD_FAILURES + 1], "password1234", "trusted-device-token")
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.verificationRequired").value(false))
                .andExpect(jsonPath("$.accessToken").isString)
        }
    }

    @Nested
    @DisplayName("POST /api/v1/admin/auth/login/verify - 인증 코드 확인")
    inner class VerifyTests {

        @Autowired
        private lateinit var bannedIpRepository: BannedIpRepository

        @Autowired
        private lateinit var challengeRepository: AdminLoginChallengeRepository

        @Autowired
        private lateinit var transactionManager: PlatformTransactionManager

        // 다른 테스트의 로그인 실패 기록(127.0.0.1)과 섞이지 않도록 프록시가 붙인 주소를 따로 쓴다
        private val clientIp = "198.51.100.77"
        private val code = "123456"

        @BeforeEach
        fun fixCode() {
            // Discord 로 보내는 코드는 커밋 뒤에만 나가므로(테스트 트랜잭션은 롤백) 코드를 고정해 둔다
            mockkObject(AdminLoginSecrets)
            every { AdminLoginSecrets.newCode() } returns code
        }

        // 실패 기록은 REQUIRES_NEW 로 커밋되어 테스트 트랜잭션과 함께 롤백되지 않는다
        @AfterEach
        fun cleanUp() {
            unmockkObject(AdminLoginSecrets)
            TransactionTemplate(transactionManager).apply {
                propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
            }.executeWithoutResult {
                bannedIpRepository.findByIpAddress(clientIp)?.let(bannedIpRepository::delete)
            }
        }

        // 운영에서는 요청마다 트랜잭션이 따로라 매번 새로 읽는다. 테스트 트랜잭션에 남은 엔티티를 비워 같게 맞춘다
        private fun ResultActions.endOfRequest(): ResultActions = also {
            entityManager.flush()
            entityManager.clear()
        }

        private fun login(deviceToken: String? = null) =
            mockMvc.perform(
                post("/api/v1/admin/auth/login")
                    .header("X-Forwarded-For", clientIp)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            mapOf("adminId" to "testadmin", "password" to "password1234", "deviceToken" to deviceToken)
                        )
                    )
            ).andDo(print()).endOfRequest()

        private fun verify(challengeToken: String, code: String) =
            mockMvc.perform(
                post("/api/v1/admin/auth/login/verify")
                    .header("X-Forwarded-For", clientIp)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(mapOf("challengeToken" to challengeToken, "code" to code)))
            ).andDo(print()).endOfRequest()

        private fun ResultActions.field(name: String): String =
            objectMapper.readTree(andReturn().response.contentAsString)[name].asText()

        private fun challengeToken(): String =
            login().andExpect(status().isOk).andExpect(jsonPath("$.verificationRequired").value(true)).field("challengeToken")

        @Test
        @DisplayName("Discord 로 받은 코드를 확인하면 관리자 토큰과 기기 토큰을 주고, 그 토큰으로 관리자 API 를 쓴다")
        fun verifiesCode() {
            val result = verify(challengeToken(), code)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.accessToken").isString)
                .andExpect(jsonPath("$.deviceToken").isString)

            mockMvc.perform(get("/api/v1/admins").header("Authorization", "Bearer ${result.field("accessToken")}"))
                .andExpect(status().isOk)
        }

        @Test
        @DisplayName("기기 토큰을 함께 보내면 인증 코드 없이 관리자 토큰을 준다")
        fun trustedDeviceSkipsCode() {
            val deviceToken = verify(challengeToken(), code).andExpect(status().isOk).field("deviceToken")

            login(deviceToken)
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.verificationRequired").value(false))
                .andExpect(jsonPath("$.accessToken").isString)
                .andExpect(jsonPath("$.challengeToken").doesNotExist())
        }

        @Test
        @DisplayName("틀린 코드는 400 과 남은 시도 횟수를 알리고 로그인 실패로 세며, 같은 요청에 맞는 코드를 보내면 통과한다")
        fun wrongCodeThenRightCode() {
            val challengeToken = challengeToken()

            verify(challengeToken, "000000")
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.message").value("인증 코드가 일치하지 않습니다 (남은 시도 4회)"))

            assertEquals(1, challengeRepository.findAll().single().failedAttempts)
            assertEquals(1, bannedIpRepository.findByIpAddress(clientIp)?.failureCount)
            verify(challengeToken, code).andExpect(status().isOk)
        }

        @Test
        @DisplayName("확인한 요청은 다시 쓸 수 없다")
        fun challengeIsSingleUse() {
            val challengeToken = challengeToken()
            verify(challengeToken, code).andExpect(status().isOk)

            verify(challengeToken, code)
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.message").value("인증 시간이 지났거나 이미 쓴 요청입니다. 처음부터 다시 로그인해 주세요"))
        }

        @Test
        @DisplayName("코드가 숫자 6자리가 아니면 시도로 세지 않고 400 을 반환한다")
        fun rejectsMalformedCode() {
            val challengeToken = challengeToken()

            verify(challengeToken, "12ab").andExpect(status().isBadRequest)

            assertEquals(0, challengeRepository.findAll().single().failedAttempts)
            assertNull(bannedIpRepository.findByIpAddress(clientIp))
        }

        @Test
        @DisplayName("확인 토큰은 관리자 토큰이 아니다")
        fun challengeTokenIsNotAccessToken() {
            mockMvc.perform(get("/api/v1/admins").header("Authorization", "Bearer ${challengeToken()}"))
                .andExpect(status().isUnauthorized)
        }
    }

    @Nested
    @DisplayName("관리자 권한은 관리자 로그인으로만 얻는다")
    inner class AdminTokenOnlyTests {

        @Test
        @DisplayName("관리자인 사용자의 소셜 로그인 토큰으로는 관리자 API 가 403")
        fun userTokenOfAdminIsForbidden() {
            mockMvc.perform(get("/api/v1/admins").header("Authorization", authHeader(adminUser.id!!)))
                .andExpect(status().isForbidden)
        }

        @Test
        @DisplayName("관리자 토큰이면 관리자 API 를 쓴다")
        fun adminTokenIsAllowed() {
            mockMvc.perform(get("/api/v1/admins").header("Authorization", adminAuthHeader(adminUser.id!!)))
                .andExpect(status().isOk)
        }
    }

    @Nested
    @DisplayName("POST /api/v1/admin/auth/register - 제공하지 않는 엔드포인트")
    inner class RegisterRemovedTests {

        private fun adminCount(): Long =
            entityManager.createQuery("SELECT COUNT(a) FROM Admin a", Long::class.javaObjectType).singleResult

        private fun callRegister(authorization: String?, targetUserId: Long?) =
            mockMvc.perform(
                post("/api/v1/admin/auth/register")
                    .apply { authorization?.let { header("Authorization", it) } }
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

            callRegister(adminAuthHeader(adminUser.id!!), target.id).andExpect(status().isNotFound)

            assertEquals(before, adminCount())
        }

        @Test
        @DisplayName("로그인한 일반 사용자가 본인을 대상으로 호출해도 404를 반환하고 관리자가 생성되지 않는다")
        fun notFoundForNormalUser() {
            val normal = TestFixtures.user(nickname = "일반유저", providerId = "normal-provider").also(entityManager::persist)
            entityManager.flush()
            val before = adminCount()

            callRegister(authHeader(normal.id!!), normal.id).andExpect(status().isNotFound)

            assertEquals(before, adminCount())
        }

        @Test
        @DisplayName("인증 없이 호출하면 401을 반환한다")
        fun unauthorized() {
            callRegister(null, adminUser.id).andExpect(status().isUnauthorized)
        }
    }
}
