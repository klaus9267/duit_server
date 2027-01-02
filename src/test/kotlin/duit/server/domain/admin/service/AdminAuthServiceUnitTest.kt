package duit.server.domain.admin.service

import duit.server.application.security.JwtTokenProvider
import duit.server.domain.admin.entity.Admin
import duit.server.domain.admin.entity.AdminLoginChallenge
import duit.server.domain.admin.entity.AdminLoginFailure
import duit.server.domain.admin.entity.AdminTrustedDevice
import duit.server.domain.admin.repository.AdminLoginChallengeRepository
import duit.server.domain.admin.repository.AdminLoginFailureRepository
import duit.server.domain.admin.repository.AdminRepository
import duit.server.domain.admin.repository.AdminTrustedDeviceRepository
import duit.server.domain.admin.repository.BannedIpRepository
import duit.server.domain.auth.dto.LoginClient
import duit.server.domain.user.entity.User
import duit.server.infrastructure.external.discord.dto.AdminLoginCodeNotice
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.security.crypto.password.PasswordEncoder
import java.time.LocalDateTime

@DisplayName("AdminAuthService 단위 테스트")
class AdminAuthServiceUnitTest {

    private lateinit var adminRepository: AdminRepository
    private lateinit var bannedIpRepository: BannedIpRepository
    private lateinit var bannedIpService: BannedIpService
    private lateinit var passwordEncoder: PasswordEncoder
    private lateinit var jwtTokenProvider: JwtTokenProvider
    private lateinit var adminLoginAlert: AdminLoginAlert
    private lateinit var challengeRepository: AdminLoginChallengeRepository
    private lateinit var trustedDeviceRepository: AdminTrustedDeviceRepository
    private lateinit var loginCodeSender: AdminLoginCodeSender
    private lateinit var loginFailureRepository: AdminLoginFailureRepository
    private lateinit var adminAuthService: AdminAuthService

    private val ip = "192.168.1.1"
    private val client = LoginClient(ip, "test-agent")

    private lateinit var user: User
    private lateinit var admin: Admin

    @BeforeEach
    fun setUp() {
        adminRepository = mockk()
        bannedIpRepository = mockk()
        bannedIpService = mockk(relaxed = true)
        passwordEncoder = mockk()
        jwtTokenProvider = mockk()
        adminLoginAlert = mockk(relaxed = true)
        challengeRepository = mockk()
        trustedDeviceRepository = mockk()
        loginCodeSender = mockk(relaxed = true)
        every { loginCodeSender.isConfigured() } returns true
        loginFailureRepository = mockk()
        every { loginFailureRepository.save(any()) } answers { firstArg() }
        every { loginFailureRepository.countByAdminAndCreatedAtAfter(any(), any()) } returns 0
        adminAuthService = service(loginCodeEnabled = true)

        user = User(id = 1L, nickname = "관리자", providerId = "admin-p1")
        admin = Admin(id = 1L, user = user, adminId = "testadmin", password = "encoded-pw")

        every { bannedIpRepository.existsByIpAddressAndIsBannedTrue(ip) } returns false
        every { passwordEncoder.encode(any()) } returns "decoy-pw"
        every { passwordEncoder.matches(any(), "decoy-pw") } returns false
        every { jwtTokenProvider.createAdminAccessToken(1L) } returns "admin-jwt"
    }

    private fun service(loginCodeEnabled: Boolean) = AdminAuthService(
        adminRepository, bannedIpRepository, bannedIpService, passwordEncoder, jwtTokenProvider, adminLoginAlert,
        challengeRepository, trustedDeviceRepository, loginCodeSender, loginFailureRepository, loginCodeEnabled,
    )

    private fun givenPassword(password: String, matches: Boolean) {
        every { adminRepository.findAllByAdminId("testadmin") } returns listOf(admin)
        every { passwordEncoder.matches(password, "encoded-pw") } returns matches
    }

    private fun givenCodeRequestsInWindow(count: Long) {
        every { challengeRepository.countByAdminAndCreatedAtAfter(admin, any()) } returns count
        every { challengeRepository.save(any()) } answers { firstArg() }
    }

    private fun trustedDevice(deviceToken: String, owner: Admin = admin, expiresAt: LocalDateTime = LocalDateTime.now().plusDays(1)) =
        AdminTrustedDevice(
            admin = owner,
            tokenHash = AdminLoginSecrets.hash(deviceToken),
            ipAddress = "203.0.113.1",
            userAgent = null,
            expiresAt = expiresAt,
        )

    @Nested
    @DisplayName("생성")
    inner class Construction {

        @Test
        @DisplayName("인증 코드를 켰는데 코드를 보낼 웹훅이 없으면 시작하지 않는다")
        fun failsWithoutWebhook() {
            every { loginCodeSender.isConfigured() } returns false

            assertThrows<IllegalArgumentException> { service(loginCodeEnabled = true) }
        }

        @Test
        @DisplayName("인증 코드를 끄면 웹훅이 없어도 시작한다")
        fun startsWithoutWebhookWhenDisabled() {
            every { loginCodeSender.isConfigured() } returns false

            assertDoesNotThrow { service(loginCodeEnabled = false) }
        }
    }

    @Nested
    @DisplayName("login")
    inner class LoginTests {

        @Test
        @DisplayName("신뢰 기기가 아니면 토큰 대신 인증 코드를 보내고 확인 토큰을 준다")
        fun requestsLoginCode() {
            givenPassword("password123", matches = true)
            givenCodeRequestsInWindow(0)
            val saved = slot<AdminLoginChallenge>()
            every { challengeRepository.save(capture(saved)) } answers { firstArg() }
            val notice = slot<AdminLoginCodeNotice>()
            every { loginCodeSender.sendAfterCommit(capture(notice)) } returns Unit

            val result = adminAuthService.login("testadmin", "password123", null, client)

            assertTrue(result.verificationRequired)
            assertNull(result.accessToken)
            assertEquals(300L, result.expiresInSeconds)
            val challengeToken = checkNotNull(result.challengeToken)
            assertTrue(notice.captured.code.matches(Regex("\\d{6}")))
            assertEquals("testadmin", notice.captured.adminId)
            assertEquals(ip, notice.captured.ip)
            assertEquals(saved.captured.expiresAt, notice.captured.expiresAt)
            // DB 에는 확인 토큰·코드 원문을 두지 않는다
            assertEquals(AdminLoginSecrets.hash(challengeToken), saved.captured.tokenHash)
            assertEquals(AdminLoginSecrets.codeHash(challengeToken, notice.captured.code), saved.captured.codeHash)
            assertEquals(ip, saved.captured.ipAddress)
            assertEquals("test-agent", saved.captured.userAgent)
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
            verify(exactly = 0) { adminLoginAlert.onAdminLogin(any(), any(), any()) }
        }

        @Test
        @DisplayName("인증 코드를 끄면 비밀번호만으로 관리자 토큰을 준다")
        fun issuesTokenWhenLoginCodeDisabled() {
            givenPassword("password123", matches = true)

            val result = service(loginCodeEnabled = false).login("testadmin", "password123", null, client)

            assertEquals("admin-jwt", result.accessToken)
            assertFalse(result.verificationRequired)
            verify(exactly = 1) { adminLoginAlert.onAdminLogin(admin, client, AdminLoginMethod.PASSWORD) }
            verify(exactly = 0) { challengeRepository.save(any()) }
        }

        @Test
        @DisplayName("유효한 신뢰 기기 토큰을 함께 보내면 인증 코드 없이 관리자 토큰을 준다")
        fun issuesTokenForTrustedDevice() {
            givenPassword("password123", matches = true)
            every { trustedDeviceRepository.findByTokenHash(AdminLoginSecrets.hash("device-token")) } returns trustedDevice("device-token")

            val result = adminAuthService.login("testadmin", "password123", "device-token", client)

            assertEquals("admin-jwt", result.accessToken)
            assertFalse(result.verificationRequired)
            assertNull(result.challengeToken)
            verify(exactly = 1) { adminLoginAlert.onAdminLogin(admin, client, AdminLoginMethod.TRUSTED_DEVICE) }
            verify(exactly = 0) { challengeRepository.save(any()) }
            verify(exactly = 0) { loginCodeSender.sendAfterCommit(any()) }
        }

        @Test
        @DisplayName("만료된 신뢰 기기는 인증 코드를 요구한다")
        fun requiresCodeForExpiredDevice() {
            givenPassword("password123", matches = true)
            givenCodeRequestsInWindow(0)
            every { trustedDeviceRepository.findByTokenHash(AdminLoginSecrets.hash("device-token")) } returns
                trustedDevice("device-token", expiresAt = LocalDateTime.now().minusMinutes(1))

            val result = adminAuthService.login("testadmin", "password123", "device-token", client)

            assertTrue(result.verificationRequired)
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("다른 관리자의 신뢰 기기는 인증 코드를 요구한다")
        fun requiresCodeForOtherAdminsDevice() {
            givenPassword("password123", matches = true)
            givenCodeRequestsInWindow(0)
            val other = Admin(id = 2L, user = User(id = 2L, nickname = "다른관리자", providerId = "admin-p2"), adminId = "other", password = "pw")
            every { trustedDeviceRepository.findByTokenHash(AdminLoginSecrets.hash("device-token")) } returns
                trustedDevice("device-token", owner = other)

            val result = adminAuthService.login("testadmin", "password123", "device-token", client)

            assertTrue(result.verificationRequired)
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("모르는 기기 토큰이면 인증 코드를 요구한다")
        fun requiresCodeForUnknownDevice() {
            givenPassword("password123", matches = true)
            givenCodeRequestsInWindow(0)
            every { trustedDeviceRepository.findByTokenHash(any()) } returns null

            val result = adminAuthService.login("testadmin", "password123", "unknown", client)

            assertTrue(result.verificationRequired)
        }

        @Test
        @DisplayName("비밀번호가 틀리면 신뢰 기기 토큰이 있어도 실패로 센다")
        fun deviceTokenDoesNotSkipPassword() {
            givenPassword("wrongpw", matches = false)
            every { trustedDeviceRepository.findByTokenHash(AdminLoginSecrets.hash("device-token")) } returns trustedDevice("device-token")

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("testadmin", "wrongpw", "device-token", client)
            }
            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
            verify(exactly = 1) { loginFailureRepository.save(any()) }
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("10분 안에 인증 코드를 5번 요청했으면 더 보내지 않는다 (IllegalStateException)")
        fun limitsCodeRequests() {
            givenPassword("password123", matches = true)
            givenCodeRequestsInWindow(AdminAuthService.MAX_CODE_REQUESTS_PER_WINDOW.toLong())

            assertThrows<IllegalStateException> {
                adminAuthService.login("testadmin", "password123", null, client)
            }
            verify(exactly = 0) { challengeRepository.save(any()) }
            verify(exactly = 0) { loginCodeSender.sendAfterCommit(any()) }
        }

        @Test
        @DisplayName("차단된 IP에서 로그인하면 IllegalStateException이 발생한다")
        fun throwsOnBannedIp() {
            every { bannedIpRepository.existsByIpAddressAndIsBannedTrue(ip) } returns true

            assertThrows<IllegalStateException> {
                adminAuthService.login("testadmin", "password123", null, client)
            }
        }

        @Test
        @DisplayName("존재하지 않는 adminId로 로그인하면 실패 처리 후 IllegalArgumentException이 발생한다")
        fun throwsOnWrongAdminId() {
            every { adminRepository.findAllByAdminId("wrongadmin") } returns emptyList()

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("wrongadmin", "password123", null, client)
            }
            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
        }

        @Test
        @DisplayName("존재하지 않는 adminId 도 비밀번호를 견주는 시간을 똑같이 쓴다")
        fun spendsSameTimeOnUnknownAdminId() {
            every { adminRepository.findAllByAdminId("wrongadmin") } returns emptyList()

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("wrongadmin", "password123", null, client)
            }
            verify(exactly = 1) { passwordEncoder.matches("password123", "decoy-pw") }
        }

        @Test
        @DisplayName("잘못된 비밀번호로 로그인하면 실패 처리 후 IllegalArgumentException이 발생한다")
        fun throwsOnWrongPassword() {
            givenPassword("wrongpw", matches = false)

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("testadmin", "wrongpw", null, client)
            }
            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
            verify(exactly = 0) { loginCodeSender.sendAfterCommit(any()) }
        }

        @Test
        @DisplayName("같은 adminId의 행이 둘 이상이면 비밀번호가 맞아도 로그인을 거부하고 실패 처리한다")
        fun rejectsAmbiguousAdminId() {
            val duplicate = Admin(id = 2L, user = User(id = 2L, nickname = "다른관리자", providerId = "admin-p2"), adminId = "testadmin", password = "encoded-pw")
            every { adminRepository.findAllByAdminId("testadmin") } returns listOf(admin, duplicate)
            every { passwordEncoder.matches("password123", "encoded-pw") } returns true

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("testadmin", "password123", null, client)
            }
            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
            verify(exactly = 0) { loginCodeSender.sendAfterCommit(any()) }
        }
    }

    @Nested
    @DisplayName("관리자 계정별 비밀번호 실패")
    inner class PasswordFailureTests {

        private fun givenRecentFailures(count: Long) {
            every { loginFailureRepository.countByAdminAndCreatedAtAfter(admin, any()) } returns count
        }

        @Test
        @DisplayName("틀린 비밀번호는 관리자 계정에도 접속 주소와 함께 남긴다")
        fun recordsFailureForAdmin() {
            givenPassword("wrongpw", matches = false)
            val saved = slot<AdminLoginFailure>()
            every { loginFailureRepository.save(capture(saved)) } answers { firstArg() }

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("testadmin", "wrongpw", null, client)
            }

            assertEquals(admin, saved.captured.admin)
            assertEquals(ip, saved.captured.ipAddress)
            verify(exactly = 0) { adminLoginAlert.onPasswordFailureLimit(any(), any(), any(), any(), any()) }
        }

        @Test
        @DisplayName("없는 관리자 ID 의 실패는 계정 기록을 남기지 않는다")
        fun unknownAdminIdIsNotRecorded() {
            every { adminRepository.findAllByAdminId("nobody") } returns emptyList()

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("nobody", "password123", null, client)
            }

            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
            verify(exactly = 0) { loginFailureRepository.save(any()) }
        }

        @Test
        @DisplayName("실패가 한도에 닿는 순간 Discord 로 한 번 알린다")
        fun alertsWhenLimitReached() {
            givenPassword("wrongpw", matches = false)
            every { loginFailureRepository.countByAdminAndCreatedAtAfter(admin, any()) } returnsMany listOf(
                AdminAuthService.MAX_PASSWORD_FAILURES - 1L,
                AdminAuthService.MAX_PASSWORD_FAILURES.toLong(),
            )

            assertThrows<IllegalArgumentException> {
                adminAuthService.login("testadmin", "wrongpw", null, client)
            }

            verify(exactly = 1) {
                adminLoginAlert.onPasswordFailureLimit(
                    admin, ip, AdminAuthService.MAX_PASSWORD_FAILURES.toLong(), AdminAuthService.PASSWORD_FAILURE_WINDOW, any()
                )
            }
        }

        @Test
        @DisplayName("한도에 닿은 계정은 신뢰 기기가 아니면 비밀번호가 맞아도 틀린 비밀번호와 같은 응답을 준다")
        fun limitedAccountAnswersLikeWrongPassword() {
            givenPassword("password123", matches = true)
            givenRecentFailures(AdminAuthService.MAX_PASSWORD_FAILURES.toLong())

            val exception = assertThrows<IllegalArgumentException> {
                adminAuthService.login("testadmin", "password123", null, client)
            }

            assertEquals("아이디 또는 비밀번호가 일치하지 않습니다", exception.message)
            verify(exactly = 0) { passwordEncoder.matches(any(), "encoded-pw") }
            verify(exactly = 1) { passwordEncoder.matches("password123", "decoy-pw") }
            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
            verify(exactly = 0) { loginFailureRepository.save(any()) }
            verify(exactly = 0) { loginCodeSender.sendAfterCommit(any()) }
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("한도에 닿은 계정도 신뢰 기기에서는 비밀번호를 확인해 로그인한다")
        fun trustedDeviceStillLogsIn() {
            givenPassword("password123", matches = true)
            givenRecentFailures(AdminAuthService.MAX_PASSWORD_FAILURES + 5L)
            every { trustedDeviceRepository.findByTokenHash(AdminLoginSecrets.hash("device-token")) } returns trustedDevice("device-token")

            val result = adminAuthService.login("testadmin", "password123", "device-token", client)

            assertEquals("admin-jwt", result.accessToken)
            verify(exactly = 1) { adminLoginAlert.onAdminLogin(admin, client, AdminLoginMethod.TRUSTED_DEVICE) }
        }

        @Test
        @DisplayName("한도 아래면 다른 주소에서 온 로그인도 그대로 인증 코드를 요구한다")
        fun belowLimitProceeds() {
            givenPassword("password123", matches = true)
            givenRecentFailures(AdminAuthService.MAX_PASSWORD_FAILURES - 1L)
            givenCodeRequestsInWindow(0)

            val result = adminAuthService.login("testadmin", "password123", null, client)

            assertTrue(result.verificationRequired)
        }
    }

    @Nested
    @DisplayName("verifyLoginCode")
    inner class VerifyLoginCodeTests {

        private val challengeToken = "challenge-token"
        private val code = "123456"

        private fun challenge(
            expiresAt: LocalDateTime = LocalDateTime.now().plusMinutes(5),
            failedAttempts: Int = 0,
            verifiedAt: LocalDateTime? = null,
        ) = AdminLoginChallenge(
            admin = admin,
            tokenHash = AdminLoginSecrets.hash(challengeToken),
            codeHash = AdminLoginSecrets.codeHash(challengeToken, code),
            ipAddress = ip,
            userAgent = "test-agent",
            expiresAt = expiresAt,
            failedAttempts = failedAttempts,
            verifiedAt = verifiedAt,
        ).also { every { challengeRepository.findForUpdateByTokenHash(AdminLoginSecrets.hash(challengeToken)) } returns it }

        @Test
        @DisplayName("맞는 코드면 관리자 토큰과 30일 동안 쓰는 기기 토큰을 준다")
        fun verifiesCode() {
            val challenge = challenge()
            val device = slot<AdminTrustedDevice>()
            every { trustedDeviceRepository.save(capture(device)) } answers { firstArg() }
            val before = LocalDateTime.now()

            val result = adminAuthService.verifyLoginCode(challengeToken, code, client)

            assertEquals("admin-jwt", result.accessToken)
            assertEquals(AdminLoginSecrets.hash(result.deviceToken), device.captured.tokenHash)
            assertEquals(admin, device.captured.admin)
            assertEquals(ip, device.captured.ipAddress)
            assertFalse(device.captured.expiresAt.isBefore(before.plusDays(30)))
            assertTrue(device.captured.expiresAt.isBefore(LocalDateTime.now().plusDays(30).plusSeconds(1)))
            assertNotNull(challenge.verifiedAt)
            verify(exactly = 1) { adminLoginAlert.onAdminLogin(admin, client, AdminLoginMethod.LOGIN_CODE) }
        }

        @Test
        @DisplayName("틀린 코드면 남은 시도 횟수를 알리고 IP 로그인 실패로 센다")
        fun rejectsWrongCode() {
            val challenge = challenge()

            val ex = assertThrows<IllegalArgumentException> {
                adminAuthService.verifyLoginCode(challengeToken, "000000", client)
            }

            assertEquals("인증 코드가 일치하지 않습니다 (남은 시도 4회)", ex.message)
            assertEquals(1, challenge.failedAttempts)
            assertNull(challenge.verifiedAt)
            verify(exactly = 1) { bannedIpService.handleLoginFailure(ip) }
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
            verify(exactly = 0) { trustedDeviceRepository.save(any()) }
        }

        @Test
        @DisplayName("마지막 시도까지 틀리면 처음부터 다시 로그인하라고 알린다")
        fun rejectsLastAttempt() {
            val challenge = challenge(failedAttempts = AdminLoginChallenge.MAX_ATTEMPTS - 1)

            val ex = assertThrows<IllegalArgumentException> {
                adminAuthService.verifyLoginCode(challengeToken, "000000", client)
            }

            assertEquals("인증 코드가 일치하지 않습니다. 처음부터 다시 로그인해 주세요", ex.message)
            assertEquals(AdminLoginChallenge.MAX_ATTEMPTS, challenge.failedAttempts)
        }

        @Test
        @DisplayName("시도를 다 쓴 요청은 맞는 코드도 받지 않는다")
        fun rejectsExhaustedChallenge() {
            challenge(failedAttempts = AdminLoginChallenge.MAX_ATTEMPTS)

            assertThrows<IllegalArgumentException> {
                adminAuthService.verifyLoginCode(challengeToken, code, client)
            }
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("만료된 요청은 맞는 코드도 받지 않는다")
        fun rejectsExpiredChallenge() {
            challenge(expiresAt = LocalDateTime.now().minusSeconds(1))

            val ex = assertThrows<IllegalArgumentException> {
                adminAuthService.verifyLoginCode(challengeToken, code, client)
            }

            assertEquals("인증 시간이 지났거나 이미 쓴 요청입니다. 처음부터 다시 로그인해 주세요", ex.message)
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("이미 확인한 요청은 다시 쓸 수 없다")
        fun rejectsUsedChallenge() {
            challenge(verifiedAt = LocalDateTime.now().minusMinutes(1))

            assertThrows<IllegalArgumentException> {
                adminAuthService.verifyLoginCode(challengeToken, code, client)
            }
            verify(exactly = 0) { jwtTokenProvider.createAdminAccessToken(any()) }
        }

        @Test
        @DisplayName("모르는 확인 토큰이면 거부한다")
        fun rejectsUnknownChallenge() {
            every { challengeRepository.findForUpdateByTokenHash(any()) } returns null

            assertThrows<IllegalArgumentException> {
                adminAuthService.verifyLoginCode("unknown", code, client)
            }
        }

        @Test
        @DisplayName("차단된 IP에서는 코드를 확인하지 않는다")
        fun rejectsBannedIp() {
            every { bannedIpRepository.existsByIpAddressAndIsBannedTrue(ip) } returns true

            assertThrows<IllegalStateException> {
                adminAuthService.verifyLoginCode(challengeToken, code, client)
            }
            verify(exactly = 0) { challengeRepository.findForUpdateByTokenHash(any()) }
        }
    }
}
