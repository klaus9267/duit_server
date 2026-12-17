package duit.server.application.security

import duit.server.domain.admin.repository.AdminRepository
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component

/**
 * 관리자 권한 판정. 관리자(admins 에 있는 사용자)의 JWT 이거나, 허용된 곳에서는 운영 도구 API 키.
 *
 * - 인증 없음: AuthenticationCredentialsNotFoundException → 401
 * - 관리자 아님, 또는 API 키를 받지 않는 곳에 API 키: AccessDeniedException → 403
 */
@Component
class AdminAccess(
    private val adminRepository: AdminRepository,
) {
    fun check(allowApiKey: Boolean) {
        when (val principal = currentPrincipal()) {
            is ServiceClient -> if (!allowApiKey) throw AccessDeniedException("API 키로는 사용할 수 없는 기능입니다.")
            is Long -> if (!adminRepository.existsByUserId(principal)) throw AccessDeniedException("관리자 권한이 필요합니다.")
            else -> throw AuthenticationCredentialsNotFoundException("인증이 필요합니다.")
        }
    }

    /** 관리자이거나 API 키인지. 예외 없이 결과만 본다 (승인 대기 행사 상세처럼 없는 것처럼 보여야 할 때) */
    fun isGranted(): Boolean = when (val principal = currentPrincipal()) {
        is ServiceClient -> true
        is Long -> adminRepository.existsByUserId(principal)
        else -> false
    }

    private fun currentPrincipal(): Any? = SecurityContextHolder.getContext().authentication?.principal
}
