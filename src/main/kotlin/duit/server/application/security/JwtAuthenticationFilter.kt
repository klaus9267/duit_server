package duit.server.application.security

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.util.StringUtils
import org.springframework.web.filter.OncePerRequestFilter

@Component
class JwtAuthenticationFilter(
    private val jwtTokenProvider: JwtTokenProvider,
    private val apiKeyAuthenticator: ApiKeyAuthenticator,
    private val signedOutDevices: SignedOutDevices,
) : OncePerRequestFilter() {
    
    companion object {
        /** 로그아웃한 기기의 토큰이었다는 표시. 401 응답의 코드를 정하는 데 쓴다 ([JwtAuthenticationEntryPoint]) */
        const val DEVICE_SIGNED_OUT_ATTRIBUTE = "duit.device-signed-out"
        private const val AUTHORIZATION_HEADER = "Authorization"
        private const val BEARER_PREFIX = "Bearer "
    }
    
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val token = resolveToken(request)
        
        // 사용자 JWT 가 아니면 운영 도구 API 키인지 본다
        val authentication = token?.let { jwtTokenProvider.getAuthenticationOrNull(it) ?: apiKeyAuthenticator.authenticateOrNull(it) }
        if (authentication != null && isSignedOut(authentication)) {
            request.setAttribute(DEVICE_SIGNED_OUT_ATTRIBUTE, true)
        } else if (authentication != null) {
            SecurityContextHolder.getContext().authentication = authentication
        }
        
        filterChain.doFilter(request, response)
    }

    private fun isSignedOut(authentication: Authentication): Boolean =
        (authentication.details as? DeviceSession)?.let(signedOutDevices::isSignedOut) ?: false
    
    /**
     * HTTP 요청 헤더에서 JWT 토큰 추출
     */
    private fun resolveToken(request: HttpServletRequest): String? {
        val bearerToken = request.getHeader(AUTHORIZATION_HEADER)
        
        return if (StringUtils.hasText(bearerToken) && bearerToken.startsWith(BEARER_PREFIX)) {
            bearerToken.substring(BEARER_PREFIX.length)
        } else {
            null
        }
    }
}
