package duit.server.domain.auth.service

import duit.server.application.security.JwtTokenProvider
import duit.server.domain.auth.dto.AuthResponse
import duit.server.domain.auth.dto.FirebaseTokenClaims
import duit.server.domain.user.dto.UserResponse
import duit.server.domain.user.entity.ProviderType
import duit.server.domain.user.repository.UserRepository
import duit.server.domain.user.service.UserService
import duit.server.infrastructure.external.firebase.FirebaseTokenVerifier
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AuthService(
    private val firebaseTokenVerifier: FirebaseTokenVerifier,
    private val jwtTokenProvider: JwtTokenProvider,
    private val userRepository: UserRepository,
    private val userService: UserService
) {
    private val logger = LoggerFactory.getLogger(AuthService::class.java)

    @Transactional
    fun socialLogin(idToken: String): AuthResponse {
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
            val newUser = userService.createUser(providerType, token.uid, token.email, token.name)
            createUserElapsed = System.currentTimeMillis() - createStart
            newUser
        }

        val jwtStart = System.currentTimeMillis()
        val accessToken = jwtTokenProvider.createAccessToken(user.id!!)
        val jwtElapsed = System.currentTimeMillis() - jwtStart

        val totalElapsed = System.currentTimeMillis() - totalStart

        if (totalElapsed > 500) {
            logger.warn(
                "Slow socialLogin: total={}ms, firebase={}ms, db={}ms, createUser={}ms, jwt={}ms, isNewUser={}",
                totalElapsed, firebaseElapsed, dbElapsed, createUserElapsed, jwtElapsed, existingUser == null
            )
        }

        return AuthResponse(
            accessToken = accessToken,
            user = UserResponse.from(user),
            isNewUser = existingUser == null
        )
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