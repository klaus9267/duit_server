package duit.server.domain.auth.service

import duit.server.application.common.ErrorCode
import duit.server.application.exception.ApiException
import duit.server.application.security.JwtTokenProvider
import duit.server.domain.auth.dto.AuthResponse
import duit.server.domain.auth.dto.FirebaseTokenClaims
import duit.server.domain.auth.dto.SocialLoginRequest
import duit.server.domain.auth.dto.SocialLoginResponse
import duit.server.domain.device.service.LoginDeviceService
import duit.server.domain.user.dto.UserResponse
import duit.server.domain.user.entity.ProviderType
import duit.server.domain.user.entity.User
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.user.service.UserService
import duit.server.infrastructure.external.firebase.FirebaseTokenVerifier
import duit.server.infrastructure.external.firebase.InvalidIdTokenException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AuthService(
    private val firebaseTokenVerifier: FirebaseTokenVerifier,
    private val jwtTokenProvider: JwtTokenProvider,
    private val userRepository: UserRepository,
    private val userService: UserService,
    private val loginDeviceService: LoginDeviceService,
) {
    private val logger = LoggerFactory.getLogger(AuthService::class.java)

    private class Login(val user: User, val isNewUser: Boolean, val authTime: Long?)

    /** 기기 정보를 보내지 않는 앱의 로그인 (`/api/v1/auth/social`) */
    @Transactional
    fun socialLogin(idToken: String): AuthResponse {
        val login = logIn(idToken)
        val userId = login.user.id!!
        login.authTime?.let { loginDeviceService.requireLoginNotEnded(userId, it) }

        return AuthResponse(
            accessToken = jwtTokenProvider.createAccessToken(userId),
            user = UserResponse.from(login.user),
            isNewUser = login.isNewUser,
        )
    }

    /** 기기를 함께 기록하는 로그인 (`/api/v2/auth/social`) */
    @Transactional
    fun socialLogin(request: SocialLoginRequest): SocialLoginResponse {
        val login = try {
            logIn(request.idToken)
        } catch (e: InvalidIdTokenException) {
            throw ApiException(ErrorCode.LOGIN_EXPIRED)
        }
        val userId = login.user.id!!
        val device = loginDeviceService.signIn(userId, request.device, login.authTime ?: 0, request.opened)

        return SocialLoginResponse(
            accessToken = jwtTokenProvider.createAccessToken(userId, device),
            user = UserResponse.from(login.user),
            isNewUser = login.isNewUser,
            deviceId = device.deviceId,
        )
    }

    private fun logIn(idToken: String): Login {
        val totalStart = System.currentTimeMillis()
        val trimmedToken = idToken.trim()

        require(trimmedToken.isNotBlank() && trimmedToken != "null") {
            "ID 토큰이 비어있습니다. 올바른 Firebase ID 토큰을 전달해주세요."
        }

        val firebaseStart = System.currentTimeMillis()
        val token = firebaseTokenVerifier.verifyIdToken(trimmedToken)
        val firebaseElapsed = System.currentTimeMillis() - firebaseStart
        val providerType = resolveProviderType(token)

        val dbStart = System.currentTimeMillis()
        val existingUser = userRepository.findByProviderId(token.uid)
        val dbElapsed = System.currentTimeMillis() - dbStart

        existingUser?.let {
            require(it.providerType == providerType) { "가입할 때와 다른 방식으로 로그인했습니다. 가입한 방식으로 다시 로그인해 주세요." }
        }

        var createUserElapsed = 0L
        val user = existingUser ?: run {
            val createStart = System.currentTimeMillis()
            val newUser = userService.createUser(providerType, token.uid, token.name)
            createUserElapsed = System.currentTimeMillis() - createStart
            newUser
        }

        val totalElapsed = System.currentTimeMillis() - totalStart

        if (totalElapsed > 500) {
            logger.warn(
                "Slow socialLogin: total={}ms, firebase={}ms, db={}ms, createUser={}ms, isNewUser={}",
                totalElapsed, firebaseElapsed, dbElapsed, createUserElapsed, existingUser == null
            )
        }

        return Login(user, isNewUser = existingUser == null, authTime = token.authTime)
    }

    // 앱과 웹이 제공하는 로그인 방식만 받는다. 카카오 로그인은 2026-01 앱에서 내렸다
    private fun resolveProviderType(token: FirebaseTokenClaims): ProviderType {
        val signInProvider = (token.claims["firebase"] as? Map<*, *>)?.get("sign_in_provider") as? String
        return SIGN_IN_PROVIDERS[signInProvider]
            ?: throw IllegalArgumentException("지원하지 않는 로그인 방식입니다. Google 또는 Apple 로 로그인해 주세요.")
    }

    companion object {
        private val SIGN_IN_PROVIDERS = mapOf(
            "google.com" to ProviderType.GOOGLE,
            "apple.com" to ProviderType.APPLE,
        )
    }
}
