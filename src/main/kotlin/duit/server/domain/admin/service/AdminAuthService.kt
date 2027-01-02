package duit.server.domain.admin.service

import duit.server.application.security.JwtTokenProvider
import duit.server.domain.admin.dto.AdminLoginResponse
import duit.server.domain.admin.dto.AdminLoginVerifyResponse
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
import duit.server.infrastructure.external.discord.dto.AdminLoginCodeNotice
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.LocalDateTime

/**
 * 관리자 로그인. 비밀번호가 맞아도 신뢰 기기가 아니면 Discord(관리자만 보는 채널)로 보낸 6자리 인증 코드까지 확인해야 관리자 토큰을 준다.
 * 인증 코드를 확인한 브라우저에는 기기 토큰을 주고, 그 기기 토큰을 함께 보내면 DEVICE_TRUST_PERIOD 동안 인증 코드 없이 로그인한다.
 * 비밀번호 실패는 접속 주소별(banned_ips)과 관리자 계정별(admin_login_failures)로 센다.
 * 계정 실패가 PASSWORD_FAILURE_WINDOW 안에 MAX_PASSWORD_FAILURES 번이면 신뢰 기기에서 온 로그인만 비밀번호를 확인하고,
 * 나머지는 비밀번호를 확인하지 않고 틀린 비밀번호와 같은 응답을 준다.
 */
@Service
@Transactional(readOnly = true)
class AdminAuthService(
    private val adminRepository: AdminRepository,
    private val bannedIpRepository: BannedIpRepository,
    private val bannedIpService: BannedIpService,
    private val passwordEncoder: PasswordEncoder,
    private val jwtTokenProvider: JwtTokenProvider,
    private val adminLoginAlert: AdminLoginAlert,
    private val challengeRepository: AdminLoginChallengeRepository,
    private val trustedDeviceRepository: AdminTrustedDeviceRepository,
    private val loginCodeSender: AdminLoginCodeSender,
    private val loginFailureRepository: AdminLoginFailureRepository,
    @Value("\${admin.login-code.enabled:true}")
    private val loginCodeEnabled: Boolean,
) {

    private val logger = LoggerFactory.getLogger(AdminAuthService::class.java)

    /** 확인할 비밀번호가 없을 때 대신 견주는 값. 이때만 응답이 빠르면 없는 ID 이거나 한도에 닿은 계정인 것이 드러난다 */
    private val decoyPassword by lazy { passwordEncoder.encode(AdminLoginSecrets.newToken()) }

    init {
        require(!loginCodeEnabled || loginCodeSender.isConfigured()) {
            "관리자 로그인 인증 코드를 보낼 Discord 웹훅(DISCORD_ADMIN_LOGIN_CODE_WEBHOOK_URL)이 없습니다. 인증 코드를 끄려면 ADMIN_LOGIN_CODE_ENABLED=false"
        }
    }

    // 틀린 비밀번호 기록은 400 응답이어도 커밋해 남긴다
    @Transactional(noRollbackFor = [IllegalArgumentException::class])
    fun login(adminId: String, password: String, deviceToken: String?, client: LoginClient): AdminLoginResponse {
        checkNotBanned(client.ip)
        val now = LocalDateTime.now()
        val candidate = findUniqueAdmin(adminId)
        val trustedDevice = candidate?.let { isTrustedDevice(it, deviceToken, now) } ?: false
        val admin = authenticate(candidate, password, trustedDevice, client.ip, now)
        return when {
            !loginCodeEnabled -> AdminLoginResponse.authenticated(issueAccessToken(admin, client, AdminLoginMethod.PASSWORD))
            trustedDevice -> AdminLoginResponse.authenticated(issueAccessToken(admin, client, AdminLoginMethod.TRUSTED_DEVICE))
            else -> requestLoginCode(admin, client, now)
        }
    }

    // 틀린 코드의 시도 횟수는 400 응답이어도 커밋해 남긴다
    @Transactional(noRollbackFor = [IllegalArgumentException::class])
    fun verifyLoginCode(challengeToken: String, code: String, client: LoginClient): AdminLoginVerifyResponse {
        checkNotBanned(client.ip)
        val now = LocalDateTime.now()
        val challenge = challengeRepository.findForUpdateByTokenHash(AdminLoginSecrets.hash(challengeToken))
            ?.takeIf { it.isUsable(now) }
            ?: throw IllegalArgumentException("인증 시간이 지났거나 이미 쓴 요청입니다. 처음부터 다시 로그인해 주세요")

        if (!challenge.matches(AdminLoginSecrets.codeHash(challengeToken, code))) {
            challenge.recordFailure()
            bannedIpService.handleLoginFailure(client.ip)
            throw IllegalArgumentException(
                challenge.remainingAttempts.takeIf { it > 0 }
                    ?.let { "인증 코드가 일치하지 않습니다 (남은 시도 ${it}회)" }
                    ?: "인증 코드가 일치하지 않습니다. 처음부터 다시 로그인해 주세요"
            )
        }

        challenge.markVerified(now)
        val deviceToken = AdminLoginSecrets.newToken()
        trustedDeviceRepository.save(
            AdminTrustedDevice(
                admin = challenge.admin,
                tokenHash = AdminLoginSecrets.hash(deviceToken),
                ipAddress = client.ip,
                userAgent = client.userAgent?.take(USER_AGENT_MAX_LENGTH),
                expiresAt = now.plus(DEVICE_TRUST_PERIOD),
            )
        )
        return AdminLoginVerifyResponse(
            accessToken = issueAccessToken(challenge.admin, client, AdminLoginMethod.LOGIN_CODE),
            deviceToken = deviceToken,
        )
    }

    private fun checkNotBanned(ip: String) =
        check(!bannedIpRepository.existsByIpAddressAndIsBannedTrue(ip)) { "IP가 차단되었습니다. 관리자에게 문의하세요." }

    // 아이디/비밀번호 오류는 구분하지 않는다.
    // 여러 주소에서 비밀번호를 계속 틀린 계정은 한동안 신뢰 기기가 아니면 비밀번호를 확인하지 않고 같은 응답을 준다
    private fun authenticate(candidate: Admin?, password: String, trustedDevice: Boolean, ip: String, now: LocalDateTime): Admin {
        val checkable = candidate?.takeIf { trustedDevice || countRecentPasswordFailures(it, now) < MAX_PASSWORD_FAILURES }
        val matches = passwordEncoder.matches(password, checkable?.password ?: decoyPassword)
        return checkable?.takeIf { matches }
            ?: run {
                bannedIpService.handleLoginFailure(ip)
                checkable?.let { recordPasswordFailure(it, ip, now) }
                throw IllegalArgumentException("아이디 또는 비밀번호가 일치하지 않습니다")
            }
    }

    private fun recordPasswordFailure(admin: Admin, ip: String, now: LocalDateTime) {
        loginFailureRepository.save(AdminLoginFailure(admin = admin, ipAddress = ip, createdAt = now))
        countRecentPasswordFailures(admin, now)
            .takeIf { it == MAX_PASSWORD_FAILURES.toLong() }
            ?.let { adminLoginAlert.onPasswordFailureLimit(admin, ip, it, PASSWORD_FAILURE_WINDOW, now) }
    }

    private fun countRecentPasswordFailures(admin: Admin, now: LocalDateTime): Long =
        loginFailureRepository.countByAdminAndCreatedAtAfter(admin, now.minus(PASSWORD_FAILURE_WINDOW))

    private fun isTrustedDevice(admin: Admin, deviceToken: String?, now: LocalDateTime): Boolean =
        deviceToken?.takeIf { it.isNotBlank() }
            ?.let { trustedDeviceRepository.findByTokenHash(AdminLoginSecrets.hash(it)) }
            ?.trusts(admin, now)
            ?: false

    // 비밀번호를 아는 쪽이 코드를 계속 받아 채널을 채우거나 코드를 맞혀 보지 못하도록 관리자마다 요청 수를 제한한다
    private fun requestLoginCode(admin: Admin, client: LoginClient, now: LocalDateTime): AdminLoginResponse {
        check(challengeRepository.countByAdminAndCreatedAtAfter(admin, now.minus(CODE_REQUEST_WINDOW)) < MAX_CODE_REQUESTS_PER_WINDOW) {
            "인증 코드를 너무 자주 요청했습니다. 잠시 후 다시 시도해 주세요"
        }
        val challengeToken = AdminLoginSecrets.newToken()
        val code = AdminLoginSecrets.newCode()
        val challenge = challengeRepository.save(
            AdminLoginChallenge(
                admin = admin,
                tokenHash = AdminLoginSecrets.hash(challengeToken),
                codeHash = AdminLoginSecrets.codeHash(challengeToken, code),
                ipAddress = client.ip,
                userAgent = client.userAgent?.take(USER_AGENT_MAX_LENGTH),
                expiresAt = now.plus(CODE_VALIDITY),
            )
        )
        loginCodeSender.sendAfterCommit(
            AdminLoginCodeNotice(
                adminId = admin.adminId,
                code = code,
                ip = client.ip,
                userAgent = client.userAgent,
                requestedAt = now,
                expiresAt = challenge.expiresAt,
            )
        )
        return AdminLoginResponse.verificationRequired(challengeToken, CODE_VALIDITY.seconds)
    }

    private fun issueAccessToken(admin: Admin, client: LoginClient, method: AdminLoginMethod): String =
        jwtTokenProvider.createAdminAccessToken(admin.user.id!!)
            .also { adminLoginAlert.onAdminLogin(admin, client, method) }

    // admin_id 에 unique 제약이 없는 DB 에서 같은 ID 의 행이 둘 이상이면 어느 계정인지 알 수 없으므로 로그인을 거부한다
    private fun findUniqueAdmin(adminId: String) =
        adminRepository.findAllByAdminId(adminId).let { candidates ->
            if (candidates.size > 1) logger.warn("중복된 관리자 ID 로 로그인 시도: 일치하는 행 {}개", candidates.size)
            candidates.singleOrNull()
        }

    companion object {
        val CODE_VALIDITY: Duration = Duration.ofMinutes(5)
        val DEVICE_TRUST_PERIOD: Duration = Duration.ofDays(30)
        val CODE_REQUEST_WINDOW: Duration = Duration.ofMinutes(10)
        const val MAX_CODE_REQUESTS_PER_WINDOW = 5
        val PASSWORD_FAILURE_WINDOW: Duration = Duration.ofHours(1)
        const val MAX_PASSWORD_FAILURES = 10
        private const val USER_AGENT_MAX_LENGTH = 500
    }
}
