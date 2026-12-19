package duit.server.application.security

import duit.server.domain.admin.repository.AdminRepository
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component

/**
 * 관리자 권한 판정. 관리자 로그인으로 받은 토큰(ROLE_ADMIN)이면서 admins 에 있는 사용자이거나, 허용된 곳에서는 운영 도구 API 키.
 * 소셜 로그인 토큰은 관리자인 사용자의 것이어도 관리자 권한이 없다 — 관리자 권한은 2단계 인증을 거친 관리자 로그인으로만 얻는다.
 *
 * - 인증 없음: AuthenticationCredentialsNotFoundException → 401
 * - 관리자 토큰이 아님, 관리자 아님, 또는 API 키를 받지 않는 곳에 API 키: AccessDeniedException → 403
 */
@Component
class AdminAccess(
    private val adminRepository: AdminRepository,
) {
    fun check(allowApiKey: Boolean) {
        val authentication = currentAuthentication()
        when (val principal = authentication?.principal) {
            is ServiceClient -> if (!allowApiKey) throw AccessDeniedException("API 키로는 사용할 수 없는 기능입니다.")
            is Long -> when {
                !authentication.isAdminToken() -> throw AccessDeniedException("관리자 로그인이 필요합니다.")
                !adminRepository.existsByUserId(principal) -> throw AccessDeniedException("관리자 권한이 필요합니다.")
            }
            else -> throw AuthenticationCredentialsNotFoundException("인증이 필요합니다.")
        }
    }

    /** 관리자이거나 API 키인지. 예외 없이 결과만 본다 (승인 대기 행사 상세처럼 없는 것처럼 보여야 할 때) */
    fun isGranted(): Boolean {
        val authentication = currentAuthentication()
        return when (val principal = authentication?.principal) {
            is ServiceClient -> true
            is Long -> authentication.isAdminToken() && adminRepository.existsByUserId(principal)
            else -> false
        }
    }

    private fun currentAuthentication(): Authentication? = SecurityContextHolder.getContext().authentication

    private fun Authentication?.isAdminToken(): Boolean =
        this?.authorities?.any { it.authority == JwtTokenProvider.ROLE_ADMIN } == true
}
